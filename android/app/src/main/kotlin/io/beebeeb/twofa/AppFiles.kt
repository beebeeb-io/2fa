package io.beebeeb.twofa

import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpImportRow
import uniffi.beebeeb_uniffi.OtpSource
import uniffi.beebeeb_uniffi.otpReadFile

/** Said by what is in it, so also when it was chosen under the name of another app, or shared under a name of its own. */
internal fun PickedFile.isOurBackup(): Boolean = bytes.decodeToString(0, minOf(bytes.size, 1024)).contains("\"beebeeb-2fa-backup\"")

/** Opening a file that the person chose, and putting what it holds in the vault. */
internal class Files(private val app: AppModel) {
    /** One file at a time. Going back does not stop the lock of a file that is being opened, and an Ente Auth file takes a gigabyte. */
    private val opening = Mutex()

    /** Opens the file that Android's picker or another app gave, and says where to go: the password, the overview or what is wrong. */
    suspend fun openFile(uri: Uri, source: OtpSource?, restore: Boolean): Route {
        val (bytes, trouble) = withContext<Pair<ByteArray?, FileTrouble?>>(Dispatchers.IO) {
            try {
                val read = if ((sizeOf(uri) ?: 0L) > FILE_MOST) null else readAtMost(uri, FILE_MOST)
                read to if (read == null) FileTrouble.TooLarge else null
            } catch (_: IOException) {
                null to FileTrouble.Unreadable
            } catch (_: RuntimeException) {
                // Another app gives the file, and it may refuse in any way it likes.
                null to FileTrouble.Unreadable
            }
        }
        // Also when it can't be read: "Try again" has to know what the person was looking for.
        val file = PickedFile(withContext(Dispatchers.IO) { nameOf(uri) }, bytes ?: ByteArray(0), source, restore)
        app.drafts.file = file
        if (trouble != null) return failed(trouble)
        return openFile(file, password = null) ?: Route.ImportPassword
    }

    /** With the password the person typed. Takes a second, or ten. Null: that password does not open this file. */
    suspend fun openFile(file: PickedFile, password: String?): Route? = try {
        val import = opening.withLock { withContext(Dispatchers.IO) { otpReadFile(file.name, file.bytes, password) } }
        app.drafts.import = ImportDraft(import, file.restore)
        // Without a password anybody can read it, and it is not needed any more.
        if (password == null) forget(file)
        Route.ImportOverview
    } catch (e: CancellationException) {
        forget(file)
        throw e
    } catch (e: OtpException) {
        when (e) {
            is OtpException.NeedsPassword, is OtpException.WrongPassword -> if (password == null) Route.ImportPassword else null
            is OtpException.NotRecognized -> failed(FileTrouble.NotRecognized)
            is OtpException.Damaged -> failed(FileTrouble.Damaged)
            is OtpException.TooLarge -> failed(FileTrouble.TooLarge)
            is OtpException.NewerVersion -> failed(FileTrouble.NewerVersion)
            is OtpException.NothingFound -> failed(FileTrouble.NothingFound)
            // The advice about memory is to export again, and a backup file of ours can't be.
            is OtpException.Internal -> failed(if ("memory" in e.detail && !file.isOurBackup()) FileTrouble.NoMemory else FileTrouble.Unreadable)
            else -> failed(FileTrouble.Unreadable)
        }
    }

    private fun forget(file: PickedFile) {
        file.bytes.fill(0)
        if (app.drafts.file === file) app.drafts.file = null
    }

    private fun failed(why: FileTrouble): Route {
        app.drafts.failed = why
        // The password page stays open when there is too little memory. Otherwise only what the person was looking for is needed, for "Try again".
        if (why != FileTrouble.NoMemory) app.drafts.file?.let {
            app.drafts.file = PickedFile(it.name, ByteArray(0), it.source, it.restore)
            it.bytes.fill(0)
        }
        return Route.ImportFailed
    }

    /**
     * Puts the chosen rows of [Drafts.import] in the vault; [Drafts.imported] says what became of them. [left]: the new codes that were not
     * chosen. False: the message was shown.
     */
    suspend fun finishImport(picks: List<UInt>, keepGroups: Boolean, left: List<OtpImportRow>): Boolean {
        val draft = app.drafts.import ?: return false
        app.importing = true
        return try {
            val imported = app.vault.slow { open ->
                val report = open.`import`(draft.import, picks, keepGroups)
                val source = draft.import.source()
                Imported(report, source, draft.import.skipped(), left, source == OtpSource.BEEBEEB_BACKUP)
            }
            app.vault.touched()
            // Only a restored backup holds the codes of an old unreadable file. Another app's export does not.
            if (imported.source == OtpSource.BEEBEEB_BACKUP) app.vault.dropOld()
            app.drafts.clear()
            app.drafts.imported = imported
            // A link that came in before the first start skips the welcome page. The import was the page.
            if (app.skipsWelcome) app.firstStartDone()
            true
        } catch (_: OtpException.Storage) {
            app.say(R.string.import_full)
            false
        } catch (_: OtpException.TooMany) {
            app.say(R.string.import_too_many)
            false
        } catch (_: OtpException) {
            app.sayFailed()
            false
        } catch (_: VaultClosed) {
            app.sayFailed()
            false
        } finally {
            app.importing = false
        }
    }

    private fun nameOf(uri: Uri): String = try {
        app.parts.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
        }
    } catch (_: RuntimeException) {
        null
    } ?: uri.lastPathSegment.orEmpty()

    /** Null when the app that gives the file does not say. */
    private fun sizeOf(uri: Uri): Long? = try {
        app.parts.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    } catch (_: RuntimeException) {
        null
    }

    /** Null when it is larger than [most]. */
    @Throws(IOException::class)
    private fun readAtMost(uri: Uri, most: Int): ByteArray? {
        val input = app.parts.contentResolver.openInputStream(uri) ?: throw IOException("no file")
        return input.use {
            val out = ByteArrayOutputStream()
            val part = ByteArray(64 * 1024)
            while (true) {
                val read = it.read(part)
                if (read < 0) break
                if (out.size() + read > most) return null
                out.write(part, 0, read)
            }
            out.toByteArray()
        }
    }

    private companion object {
        const val FILE_MOST = 32 * 1024 * 1024
    }
}
