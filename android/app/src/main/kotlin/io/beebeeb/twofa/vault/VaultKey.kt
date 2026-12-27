package io.beebeeb.twofa.vault

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import uniffi.beebeeb_uniffi.otpNewVaultKey

/** What came of reading the key of the vault. */
internal sealed interface KeyFound {
    class Key(val bytes: ByteArray) : KeyFound
    data object Missing : KeyFound
    /** The Keystore no longer opens it: the key stayed on another phone, or was wiped. It never comes back. */
    data object Lost : KeyFound
    /** The Keystore does not answer. Trying again later can help. */
    data object Unavailable : KeyFound
}

/**
 * The 32 bytes that open the vault, wrapped by a key that never leaves the Keystore of this phone. That key asks for no fingerprint and no
 * unlocked session: codes have to open without internet, and the app lock is a matter of the screens. [file] lies outside every backup.
 */
internal class VaultKey(private val context: Context, private val file: File) {

    fun read(): KeyFound {
        val wrapped = try {
            AtomicFile(file).readFully()
        } catch (_: FileNotFoundException) {
            // Android says the same when it can't open a file that is there.
            return if (file.exists()) KeyFound.Unavailable else KeyFound.Missing
        } catch (_: IOException) {
            return KeyFound.Unavailable
        }
        if (wrapped.size <= IV_BYTES) return KeyFound.Lost
        // A busy or restarting Keystore, seen shortly after the phone started, can say "no such key" too. Only what every try says is true.
        var gone = 0
        repeat(TRIES) { turn ->
            if (turn > 0) Thread.sleep(PAUSE_MILLIS * turn)
            try {
                // Not made anew when it is gone: a new key would not open what the old one wrapped.
                val key = wrappingKey()
                if (key == null) gone++ else return KeyFound.Key(unwrap(wrapped, key))
            } catch (_: AEADBadTagException) {
                // Another key wrapped this.
                gone++
            } catch (e: GeneralSecurityException) {
                if (e.isForGood()) gone++
            } catch (e: ProviderException) {
                if (e.isForGood()) gone++
            } catch (_: RuntimeException) {
                // No Keystore at all for a moment: a NullPointerException up to Android 14, an IllegalStateException after it. It says nothing about the key.
            }
        }
        return if (gone == TRIES) KeyFound.Lost else KeyFound.Unavailable
    }

    /** Keeps the wrapped key that no longer opens under another name, before [make] writes a new one. */
    fun setAside() {
        if (file.exists()) file.renameTo(aside)
    }

    fun dropAside() {
        aside.delete()
    }

    private val aside get() = File(file.path + ".unreadable")

    /** Makes a new key and keeps it. It is on the disk and opens again before this returns, because a vault without its key is worth nothing. */
    @Throws(GeneralSecurityException::class, ProviderException::class, IOException::class)
    fun make(): ByteArray {
        val bytes = otpNewVaultKey()
        try {
            keep(wrap(bytes))
        } catch (e: Exception) {
            bytes.fill(0)
            throw e
        }
        return bytes
    }

    private fun wrap(bytes: ByteArray): ByteArray {
        var trouble: Exception = ProviderException("The Keystore does not open what it wrapped")
        repeat(TRIES) { turn ->
            if (turn > 0) Thread.sleep(PAUSE_MILLIS * turn)
            try {
                val key = when (turn) {
                    0 -> wrappingKey() ?: newWrappingKey()
                    // One that Android made useless. A new one takes its name.
                    1 -> newWrappingKey()
                    // Not in the security chip: that can be what does not work.
                    else -> newWrappingKey(strongBox = false)
                }
                val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
                val wrapped = cipher.iv + cipher.doFinal(bytes)
                // Asked for by its name again, as the next start does.
                val again = wrappingKey()?.let { unwrap(wrapped, it) }
                val same = again.contentEquals(bytes)
                again?.fill(0)
                if (same) return wrapped
            } catch (e: GeneralSecurityException) {
                trouble = e
            } catch (e: ProviderException) {
                trouble = e
            } catch (e: RuntimeException) {
                // No Keystore at all: a NullPointerException up to Android 14, an IllegalStateException after it.
                trouble = ProviderException(e)
            }
        }
        throw trouble
    }

    private fun keep(wrapped: ByteArray) {
        val target = AtomicFile(file)
        val out = target.startWrite()
        try {
            out.write(wrapped)
            // finishWrite only writes it in the log when the disk refuses.
            out.fd.sync()
            target.finishWrite(out)
        } catch (e: IOException) {
            target.failWrite(out)
            throw e
        }
        if (!target.readFully().contentEquals(wrapped)) {
            target.delete()
            throw IOException("The key was not kept")
        }
    }

    private fun unwrap(wrapped: ByteArray, key: SecretKey): ByteArray = Cipher.getInstance(TRANSFORMATION).run {
        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, wrapped, 0, IV_BYTES))
        doFinal(wrapped, IV_BYTES, wrapped.size - IV_BYTES)
    }

    /** What the Keystore says of a key that never comes back. By the text: before Android 13 there is no number an app may read, and the public number
     *  of a broken key is also that of a busy chip. The texts are the same since Android 9. */
    private fun Throwable.isForGood(): Boolean = generateSequence(this) { it.cause }.take(8).any { why ->
        why is KeyPermanentlyInvalidatedException ||
            why.javaClass.name == "android.security.KeyStoreException" && FOR_GOOD.any { why.message.orEmpty().startsWith(it) }
    }

    private fun wrappingKey(): SecretKey? = KeyStore.getInstance(KEYSTORE).run {
        load(null)
        getKey(ALIAS, null) as? SecretKey
    }

    private fun newWrappingKey(): SecretKey {
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)) {
            try {
                return newWrappingKey(strongBox = true)
            } catch (_: ProviderException) {
                // StrongBoxUnavailableException: full, busy or not what it says. The secure part of the processor does it instead.
            }
        }
        return newWrappingKey(strongBox = false)
    }

    private fun newWrappingKey(strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setIsStrongBoxBacked(strongBox)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "io.beebeeb.twofa.vault"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val TRIES = 3
        const val PAUSE_MILLIS = 600L
        val FOR_GOOD = listOf("Invalid key blob", "Key blob corrupted", "Key permanently invalidated", "Key not found")
    }
}
