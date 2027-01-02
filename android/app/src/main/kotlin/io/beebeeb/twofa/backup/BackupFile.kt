package io.beebeeb.twofa.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import io.beebeeb.account.toDisk
import io.beebeeb.twofa.vault.VaultView
import java.io.DataInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** With the code of a Beebeeb account in the file, Beebeeb Drive alone is no place for it. */
internal fun VaultView.holdsOwnAccount(): Boolean = snapshot.items.any { it.isBeebeebAccount }

/**
 * A new backup file on its way out: first in the cache of the app, then where the person puts it. It is locked with their password before it
 * comes here. The two small files stay when Android ends the app while its save screen is open, so that the work can go on.
 */
internal class BackupFile(context: Context) {
    private val resolver = context.contentResolver
    private val folder = File(context.cacheDir, "backup")
    private val locked = File(folder, "locked")

    /** Where it is being copied to, once that is ours to remove. */
    private val place = File(folder, "place")

    @Throws(IOException::class)
    suspend fun keep(bytes: ByteArray) = withContext(Dispatchers.IO) {
        turn.withLock {
            folder.mkdirs()
            locked.writeBytes(bytes)
        }
    }

    /** The place of a copy that was cut off. */
    suspend fun cutOff(): Uri? = withContext(Dispatchers.IO) {
        try {
            if (place.isFile) Uri.parse(place.readText()) else null
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Copies the file to [target] and reads it back. True only when what stands there is the same, byte for byte; otherwise nothing of it is
     * left there. The files in the cache are gone afterwards.
     */
    suspend fun copyTo(target: Uri): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        turn.withLock {
            // Ours to remove: a document that was just made, or one that this copy emptied. The person may have pointed at an older backup
            // file, and that one stays when nothing was written to it.
            var ours = cutOff() == target || isEmpty(target)
            val good = try {
                if (ours) place.writeText(target.toString())
                val bytes = locked.readBytes()
                outTo(target).use {
                    if (!ours) {
                        ours = true
                        place.writeText(target.toString())
                    }
                    it.write(bytes)
                    // Reading it back sees the memory of the phone. Only this tells that a full phone kept a part of it.
                    it.toDisk()
                }
                isThere(target, bytes)
            } catch (_: IOException) {
                false
            } catch (_: RuntimeException) {
                // Another app takes the file, and it may refuse in any way it likes.
                false
            }
            if (!good && ours) remove(target)
            clear()
            good
        }
    }

    /** Removes everything, also half a copy that an earlier time left behind. */
    suspend fun drop() = withContext(NonCancellable + Dispatchers.IO) {
        turn.withLock {
            cutOff()?.let(::remove)
            clear()
        }
    }

    fun clear() {
        locked.delete()
        place.delete()
    }

    @Throws(IOException::class)
    private fun outTo(target: Uri): OutputStream {
        // Emptied first: the person may have pointed at a longer file. Not every app that keeps files knows that way.
        val out = try {
            resolver.openOutputStream(target, "wt")
        } catch (_: FileNotFoundException) {
            resolver.openOutputStream(target, "w")
        } catch (_: IllegalArgumentException) {
            resolver.openOutputStream(target, "w")
        } catch (_: UnsupportedOperationException) {
            resolver.openOutputStream(target, "w")
        }
        return out ?: throw IOException("no file")
    }

    /** A document that was just made has nothing in it. When it can't be read it counts as somebody's file. */
    private fun isEmpty(target: Uri): Boolean = try {
        resolver.openInputStream(target)?.use { it.read() < 0 } ?: false
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }

    /** Some apps finish writing a while after the file was closed. A file on the phone itself is right at the first look. */
    private suspend fun isThere(target: Uri, bytes: ByteArray): Boolean {
        if (isSame(target, bytes)) return true
        for (pause in PAUSES) {
            delay(pause)
            if (isSame(target, bytes)) return true
        }
        return false
    }

    private fun isSame(target: Uri, bytes: ByteArray): Boolean = try {
        resolver.openInputStream(target)?.use { input ->
            val found = ByteArray(bytes.size)
            DataInputStream(input).readFully(found)
            found.contentEquals(bytes) && input.read() < 0
        } ?: false
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }

    private fun remove(target: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, target)
        } catch (_: IOException) {
        } catch (_: RuntimeException) {
        }
    }

    private companion object {
        /** One at a time: the start of the app cleans up what a page may be writing just then. */
        val turn = Mutex()
        val PAUSES = longArrayOf(500, 1_000, 2_000, 3_000, 4_000, 5_000)
    }
}
