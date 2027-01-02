package io.beebeeb.twofa

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uniffi.beebeeb_uniffi.OtpImport
import uniffi.beebeeb_uniffi.OtpImportReport
import uniffi.beebeeb_uniffi.OtpImportRow
import uniffi.beebeeb_uniffi.OtpNewCode
import uniffi.beebeeb_uniffi.OtpScan
import uniffi.beebeeb_uniffi.OtpSkipped
import uniffi.beebeeb_uniffi.OtpSource

/** A code that is not saved yet. [fromLink]: another app wants to add it. */
class NewCodeDraft(val code: OtpNewCode, val fromLink: Boolean = false)

/** A file the person chose. [source]: the app they said it is from; null for a backup file of ours, and for what another app shared. [restore]: it was chosen to restore a backup. */
class PickedFile(val name: String, val bytes: ByteArray, val source: OtpSource?, val restore: Boolean)

/** What was read from a file, a picture or the scanner. */
class ImportDraft(val import: OtpImport, val restore: Boolean = false)

/** What became of an import. [left]: the new codes the person did not choose, so that they are still only in the other app. */
class Imported(val report: OtpImportReport, val source: OtpSource, val skipped: List<OtpSkipped>, val left: List<OtpImportRow>, val restore: Boolean)

/** How far a long export is that comes in several QR codes. [newExport]: the last one belonged to another export, so counting began again. */
class ScanParts(val have: Int, val total: Int, val newExport: Boolean)

/** Why a file can't be used. [NoMemory]: this phone has too little memory for the lock on it. */
enum class FileTrouble { NotRecognized, Damaged, TooLarge, NewerVersion, NothingFound, Unreadable, NoMemory }

/**
 * What one screen hands to the next and nothing may store: it lives in memory only, so after Android ended the app it is gone. A screen that
 * needs one and finds null goes back.
 */
class Drafts {
    var newCode by mutableStateOf<NewCodeDraft?>(null)
    var file by mutableStateOf<PickedFile?>(null)
    var import by mutableStateOf<ImportDraft?>(null)
    var imported by mutableStateOf<Imported?>(null)
    var failed by mutableStateOf<FileTrouble?>(null)

    /** Files or pictures that another app shared, while the screen reads them. */
    var handed by mutableStateOf<HandedOver?>(null)

    /** One scan for the scanner and the pictures together, so that the parts of an export may come from both. Null: none is going on. */
    var scan: OtpScan? = null

    /** What [scan] has of an export. Null: no part of one. */
    var parts by mutableStateOf<ScanParts?>(null)

    /** Everything that was going on is finished or given up. */
    fun clear() {
        newCode = null
        file?.bytes?.fill(0)
        file = null
        import = null
        imported = null
        failed = null
        handed = null
        scan = null
        parts = null
    }
}
