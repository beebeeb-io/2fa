package io.beebeeb.twofa.vault

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpAccountRisk
import uniffi.beebeeb_uniffi.OtpBackupState
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpSnapshot
import uniffi.beebeeb_uniffi.OtpSyncState
import uniffi.beebeeb_uniffi.OtpVault
import uniffi.beebeeb_uniffi.otpNewDeviceId
import uniffi.beebeeb_uniffi.otpStartOver

/** Everything a screen needs to know after a change, read in one go. */
class VaultView(
    val snapshot: OtpSnapshot,
    val backup: OtpBackupState,
    val sync: OtpSyncState,
    val risk: OtpAccountRisk,
    val codes: List<LiveCode>,
)

enum class CantOpen {
    /** The key is not on this phone (any more). Only a backup file or the account brings the codes back. */
    WrongKey,
    Damaged,
    NewerVersion,
    /** The Keystore or the storage does not answer now. Trying again can help; nothing is thrown away for this. */
    Trouble,
}

sealed interface VaultState {
    data object Opening : VaultState
    class Open(val view: VaultView) : VaultState
    class Closed(val why: CantOpen) : VaultState
}

/** Thrown to who asks for the vault while it can't be opened. */
class VaultClosed : IllegalStateException("The vault is not open")

/**
 * The vault, open once for the whole app. Core blocks, so everything here runs away from the main thread: quick work one after the other, so
 * that what is read last is also the newest; slow work (a password, a sync) beside it.
 */
class VaultBox(context: Context, private val scope: CoroutineScope) {
    private val folder = File(context.noBackupFilesDir, "vault")
    private val file = File(folder, "codes")
    private val keyFile = File(folder, "key")
    private val deviceFile = File(folder, "device")
    private val key = VaultKey(context.applicationContext, keyFile)

    private val inTurn: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** Only touched [inTurn]. */
    private var vault: OtpVault? = null

    /** For when it can't be stored: one id for as long as the app runs. Only touched [inTurn]. */
    private var unstored: String? = null

    private val states = MutableStateFlow<VaultState>(VaultState.Opening)
    val state: StateFlow<VaultState> = states.asStateFlow()

    private val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The person changed something. What a sync brings in is not a change. */
    val changes: SharedFlow<Unit> = changed.asSharedFlow()

    /** The email of the signed-in account, for `account_risk`. */
    @Volatile
    var accountEmail: String? = null
        set(value) {
            if (field == value) return
            field = value
            scope.launch { reload() }
        }

    /** Opens the vault, or makes an empty one on a phone that never had one. Called when the app starts and for "Try again". */
    suspend fun open() = withContext(inTurn) {
        if (vault != null) return@withContext
        states.value = VaultState.Opening
        openNow()
    }

    /** Reading, and other quick work that changes nothing the person made. */
    @Throws(OtpException::class, VaultClosed::class)
    suspend fun <T> read(work: (OtpVault) -> T): T = withContext(inTurn) { work(vault ?: throw VaultClosed()) }

    /** Something the person changes. The screens follow, and a sync comes a moment later. */
    @Throws(OtpException::class, VaultClosed::class)
    suspend fun <T> change(work: (OtpVault) -> T): T = withContext(inTurn) {
        val open = vault ?: throw VaultClosed()
        val result = try {
            work(open)
        } finally {
            publish(open)
        }
        changed.tryEmit(Unit)
        result
    }

    /** Work that takes a second or longer: a password, a file. The codes keep running beside it. */
    @Throws(OtpException::class, VaultClosed::class)
    suspend fun <T> slow(work: (OtpVault) -> T): T {
        val open = read { it }
        return withContext(Dispatchers.IO) { work(open) }
    }

    /** After [slow] changed something the person made. */
    suspend fun touched() {
        reload()
        changed.tryEmit(Unit)
    }

    /** After something wrote to the vault by itself: a sync, a backup that was saved. */
    suspend fun reload() = withContext(inTurn) { vault?.let(::publish) }

    /**
     * Starts with an empty vault in the place of one that this phone can't open. [keepOld]: the unreadable file stays beside it under another
     * name. Call it with [keepOld] only when there is something to take its place: a backup file that opened, or an account.
     *
     * False when it did not start over, also when the vault turned out to open after all; the state is then Open. Does nothing when the vault
     * is open already, or when it may open later.
     */
    suspend fun startOver(keepOld: Boolean): Boolean = withContext(inTurn) {
        if (vault != null) return@withContext false
        val why = (states.value as? VaultState.Closed)?.why
        if (why != CantOpen.WrongKey && why != CantOpen.Damaged) return@withContext false
        val opened = try {
            val bytes = when (val found = key.read()) {
                is KeyFound.Key -> found.bytes
                KeyFound.Unavailable -> return@withContext false
                KeyFound.Lost, KeyFound.Missing -> {
                    key.setAside()
                    newKey()
                }
            }
            try {
                otpStartOver(file.path, bytes, deviceId(), keepOld)
            } finally {
                bytes.fill(0)
            }
        } catch (_: OtpException) {
            // Refused when the key answers again: then the codes are there and are shown.
            openNow()
            return@withContext false
        } catch (_: IOException) {
            return@withContext false
        } catch (_: GeneralSecurityException) {
            return@withContext false
        } catch (_: ProviderException) {
            return@withContext false
        }
        if (!keepOld) removeOld()
        vault = opened
        publish(opened)
        true
    }

    /** What [startOver] kept goes too. For who removes everything from this phone. */
    suspend fun dropOld() = withContext(inTurn) { removeOld() }

    private fun removeOld() {
        // Core numbers the second one and later: codes.unreadable-2.
        folder.listFiles()?.filter { it.name.startsWith(file.name + ".unreadable") }?.forEach { it.delete() }
        key.dropAside()
    }

    private fun openNow() {
        val opened = try {
            folder.mkdirs()
            val bytes = when (val found = key.read()) {
                is KeyFound.Key -> found.bytes
                KeyFound.Unavailable -> return close(CantOpen.Trouble)
                // A new key would not open the codes that are there, so none is made.
                KeyFound.Lost, KeyFound.Missing -> if (file.exists()) return close(CantOpen.WrongKey) else newKey()
            }
            try {
                OtpVault.open(file.path, bytes, deviceId())
            } finally {
                bytes.fill(0)
            }
        } catch (_: OtpException.WrongVaultKey) {
            return close(CantOpen.WrongKey)
        } catch (_: OtpException.Damaged) {
            return close(CantOpen.Damaged)
        } catch (_: OtpException.NewerVersion) {
            return close(CantOpen.NewerVersion)
        } catch (_: OtpException) {
            return close(CantOpen.Trouble)
        } catch (_: IOException) {
            return close(CantOpen.Trouble)
        } catch (_: GeneralSecurityException) {
            return close(CantOpen.Trouble)
        } catch (_: ProviderException) {
            return close(CantOpen.Trouble)
        }
        vault = opened
        publish(opened)
    }

    private fun close(why: CantOpen) {
        states.value = VaultState.Closed(why)
    }

    private fun publish(open: OtpVault) {
        states.value = VaultState.Open(
            VaultView(
                open.snapshot(),
                open.backupState(),
                open.syncState(),
                open.accountRisk(accountEmail),
                open.codesAt(System.currentTimeMillis()).map(::LiveCode),
            ),
        )
    }

    /** A new key means a new vault, and that counts as another phone. */
    private fun newKey(): ByteArray {
        unstored = null
        AtomicFile(deviceFile).delete()
        return key.make()
    }

    /** Which phone changed something, for telling two phones apart in a sync. Random, and not secret. */
    private fun deviceId(): String {
        val store = AtomicFile(deviceFile)
        val known = try {
            store.readFully().decodeToString().trim()
        } catch (_: IOException) {
            ""
        }
        if (known.isNotEmpty()) return known
        unstored?.let { return it }
        val made = otpNewDeviceId()
        try {
            val out = store.startWrite()
            try {
                out.write(made.encodeToByteArray())
                store.finishWrite(out)
            } catch (e: IOException) {
                store.failWrite(out)
                throw e
            }
        } catch (_: IOException) {
            // A full phone. The codes don't wait for it.
        }
        // finishWrite only logs a failed sync, close or rename, so the id holds for as long as the app runs either way; the next start tries again.
        unstored = made
        return made
    }
}
