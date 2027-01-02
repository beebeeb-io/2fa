package io.beebeeb.twofa.add

import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.withResumed
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Drafts
import io.beebeeb.twofa.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpNotACode
import uniffi.beebeeb_uniffi.OtpScan
import uniffi.beebeeb_uniffi.OtpScanResult

/** Pictures and QR codes being read. In the view model of the screen, so that a lock or a turn does not start it again. */
internal class PictureReading(private val app: AppModel) : ViewModel() {
    /** [reason] null: there was no QR code in it at all. */
    class Problem(val reason: OtpNotACode?)

    var picking by mutableStateOf(false)
    var reading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<Problem?>(null)

    /** Something for us. The screen takes it away. */
    var found by mutableStateOf<OtpScanResult?>(null)

    private var feeding = false

    /** The camera has to wait. */
    val busy: Boolean get() = picking || reading || feeding || problem != null || found != null

    /** What the camera saw. The answer comes in [found], also when it is not a code for us. */
    fun feed(text: String) {
        if (busy) return
        feeding = true
        viewModelScope.launch {
            try {
                found = app.feed(text)
            } finally {
                feeding = false
            }
        }
    }

    fun read(pictures: List<Uri>) {
        if (reading) return
        reading = true
        val from = app.getApplication<Application>().contentResolver
        viewModelScope.launch {
            try {
                var empty = 0
                val texts = withContext(Dispatchers.IO) {
                    pictures.flatMap {
                        ensureActive()
                        PictureReader.texts(from, it).also { found -> if (found.isEmpty()) empty++ }
                    }
                }
                // All in one go: several codes become a small import, and the parts of an export come together.
                val result = if (texts.isEmpty()) null else app.feed(texts.joinToString("\n"))
                when (result) {
                    null -> problem = Problem(null)
                    is OtpScanResult.NotACode -> problem = Problem(result.reason)
                    else -> {
                        found = result
                        // Somebody deletes the pictures after this: a code that is not in must not go unnoticed.
                        if (empty > 0) app.say(R.string.add_picture_some, empty)
                    }
                }
            } finally {
                reading = false
            }
        }
    }
}

/** Forgets the parts of an export when the screen that collects them is gone, not when another screen only lies over it. */
internal class ScanHold(private val drafts: Drafts) : ViewModel() {
    private var scan: OtpScan? = drafts.scan

    /** The scan of this screen is the one that goes on now. */
    fun follow() {
        scan = drafts.scan
    }

    /** The next screen goes on with it. */
    fun handOver() {
        scan = null
    }

    override fun onCleared() {
        if (scan == null || drafts.scan !== scan) return
        drafts.scan = null
        drafts.parts = null
    }
}

/**
 * Android's own picker for pictures, and the message when there is nothing for us in what was chosen. Call the answer to open the picker.
 * [onNothing]: nothing was chosen, or the message was closed.
 */
@Composable
internal fun rememberPictures(
    app: AppModel,
    pictures: PictureReading,
    many: Boolean,
    onNothing: () -> Unit,
    onEnterKey: () -> Unit,
    onFound: (OtpScanResult) -> Unit,
): () -> Unit {
    fun chosen(uris: List<Uri>) {
        pictures.picking = false
        if (uris.isEmpty()) onNothing() else pictures.read(uris)
    }

    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { chosen(listOfNotNull(it)) }
    val several = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(PICTURES_MOST)) { chosen(it) }
    val open = {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        pictures.picking = true
        try {
            if (many) several.launch(request) else one.launch(request)
        } catch (_: ActivityNotFoundException) {
            pictures.picking = false
            app.sayFailed()
            onNothing()
        }
    }

    val found = pictures.found
    val screen = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(found, screen) {
        // Under another screen it waits, because from there it can't go anywhere.
        if (found != null) screen.withResumed {
            pictures.found = null
            onFound(found)
        }
    }

    pictures.problem?.let { problem ->
        val close = { pictures.problem = null }
        val reason = problem.reason
        if (reason == null) {
            ADialog(
                title = stringResource(R.string.add_picture_none_title),
                text = stringResource(R.string.add_picture_none_text),
                onDismiss = {
                    close()
                    onNothing()
                },
                actions = listOf(
                    ADialogAction(stringResource(R.string.add_enter_key)) {
                        close()
                        onEnterKey()
                    },
                    ADialogAction(stringResource(if (many) R.string.add_from_pictures else R.string.add_from_picture)) {
                        close()
                        open()
                    },
                ),
            )
        } else {
            val leave = {
                close()
                onNothing()
            }
            ADialog(
                title = stringResource(titleOf(reason)),
                text = if (reason == OtpNotACode.NEWER_EXPORT) stringResource(R.string.add_qr_newer_text) else null,
                onDismiss = leave,
                actions = listOf(ADialogAction(stringResource(R.string.add_ok), onClick = leave)),
            )
        }
    }
    return open
}

/** Why a QR code is not for us. */
internal fun titleOf(reason: OtpNotACode): Int = when (reason) {
    OtpNotACode.OTHER_QR_CODE -> R.string.add_qr_other
    OtpNotACode.UNSUPPORTED_KIND -> R.string.add_qr_unsupported
    OtpNotACode.BAD_KEY -> R.string.add_qr_damaged
    OtpNotACode.NEWER_EXPORT -> R.string.add_qr_newer
}

private const val PICTURES_MOST = 40
