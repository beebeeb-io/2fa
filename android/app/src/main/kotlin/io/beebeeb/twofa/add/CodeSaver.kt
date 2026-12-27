package io.beebeeb.twofa.add

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.R
import io.beebeeb.twofa.SaveResult
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpDetails
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpNewCode

/** Saving a new code, the same for a scanned one and a typed one. Lives in the view model of the screen, so that a lock or a turn does not lose it. */
internal class CodeSaver(private val app: AppModel, private val scope: CoroutineScope) {
    /** The code is here already, or in the Trash. */
    class Known(val id: String, val name: String, val inTrash: Boolean, val code: OtpNewCode, val details: OtpDetails)

    var saving by mutableStateOf(false)
        private set

    /** Why it was not saved, as a text. The screen stays open. */
    var error by mutableStateOf<Int?>(null)
        private set
    var known by mutableStateOf<Known?>(null)

    /** The code is on the list: the screen can go. It is kept by its id. */
    var savedId by mutableStateOf<String?>(null)

    fun save(code: OtpNewCode, details: OtpDetails, anyway: Boolean = false) = start {
        when (val result = app.save(code, details, anyway)) {
            is SaveResult.Saved -> savedId = result.id
            is SaveResult.AlreadyHere -> known = knownBy(result.id, code, details)
            is SaveResult.Failed -> error = textOf(result.why)
        }
    }

    fun putBack(id: String) = start {
        try {
            app.changing { it.restore(listOf(id)) }
            app.added(id)
            savedId = id
        } catch (e: OtpException) {
            error = textOf(e)
        } catch (_: VaultClosed) {
            error = textOf(null)
        }
    }

    /** Ready for the next code. */
    fun reset() {
        error = null
        known = null
        savedId = null
    }

    private fun start(work: suspend () -> Unit) {
        if (saving || savedId != null) return
        saving = true
        error = null
        scope.launch {
            try {
                work()
            } finally {
                saving = false
            }
        }
    }

    private fun knownBy(id: String, code: OtpNewCode, details: OtpDetails): Known {
        val now = app.view.value?.snapshot
        val trashed = now?.trash?.find { it.id == id }
        val item = trashed ?: now?.items?.find { it.id == id }
        val names = if (item == null) listOf(details.service, details.account) else listOf(item.service, item.account)
        return Known(id, names.filter { it.isNotBlank() }.joinToString(", "), inTrash = trashed != null, code = code, details = details)
    }

    private fun textOf(why: OtpException?): Int = when (why) {
        is OtpException.Storage -> R.string.add_not_saved_full
        is OtpException.TooMany -> R.string.add_not_saved_many
        else -> app.wordsOf(why)
    }
}

@Composable
internal fun NotSavedBanner(saver: CodeSaver) {
    saver.error?.let { ABanner(title = stringResource(it), tone = AkTone.Red, icon = AkIcon.Error) }
}

/** "You already have this code", or it lies in the Trash. */
@Composable
internal fun KnownCodeDialog(saver: CodeSaver, openLabel: Int = R.string.add_known_open, onOpen: (id: String) -> Unit) {
    val known = saver.known ?: return
    val close = { saver.known = null }
    ADialog(
        title = stringResource(if (known.inTrash) R.string.add_known_trash_title else R.string.add_known_title),
        text = known.name,
        onDismiss = close,
        actions = listOf(
            ADialogAction(stringResource(R.string.common_cancel), onClick = close),
            ADialogAction(stringResource(R.string.add_known_anyway)) {
                close()
                saver.save(known.code, known.details, anyway = true)
            },
            if (known.inTrash) {
                ADialogAction(stringResource(R.string.add_known_restore)) {
                    close()
                    saver.putBack(known.id)
                }
            } else {
                ADialogAction(stringResource(openLabel)) {
                    close()
                    onOpen(known.id)
                }
            },
        ),
    )
}

/** Before a code that is not saved is thrown away. Back or a tap beside it stays on the screen. */
@Composable
internal fun UnsavedCodeDialog(onSave: () -> Unit, onDrop: () -> Unit, onDismiss: () -> Unit) = ADialog(
    title = stringResource(R.string.add_unsaved_title),
    text = stringResource(R.string.add_unsaved_text),
    onDismiss = onDismiss,
    actions = listOf(
        ADialogAction(stringResource(R.string.add_unsaved_drop), onClick = onDrop),
        ADialogAction(stringResource(R.string.add_save_code), onClick = onSave),
    ),
)
