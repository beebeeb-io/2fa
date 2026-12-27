package io.beebeeb.twofa.groups

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AField
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.NAME_MOST
import io.beebeeb.twofa.ui.upTo
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpGroup

/** A new group, or a new name when [rename] is given. Saves the group itself; [onDone] gets its id. */
@Composable
fun GroupNameDialog(app: AppModel, rename: OtpGroup?, onDone: (groupId: String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(rename?.name.orEmpty()) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // After any other failure Save is how to try again.
    val good = name.isNotBlank() && error != R.string.detail_group_exists

    val save: () -> Unit = {
        if (good && !saving) {
            saving = true
            error = null
            val typed = name.trim()
            scope.launch {
                try {
                    val id = app.changing { vault ->
                        if (rename == null) {
                            vault.addGroup(typed)
                        } else {
                            vault.renameGroup(rename.id, typed)
                            rename.id
                        }
                    }
                    onDone(id)
                } catch (_: OtpException.GroupExists) {
                    error = R.string.detail_group_exists
                } catch (_: OtpException.NotFound) {
                    // Another phone deleted it: there is nothing left to name.
                    onDismiss()
                    app.say(R.string.common_group_gone)
                } catch (e: OtpException) {
                    // In the dialog: a message at the bottom of the screen would lie under it.
                    error = app.wordsOf(e)
                } catch (_: VaultClosed) {
                    error = R.string.common_failed
                }
                saving = false
            }
        }
    }

    ADialog(
        title = stringResource(if (rename == null) R.string.detail_new_group else R.string.detail_rename),
        onDismiss = onDismiss,
        actions = listOf(
            ADialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
            ADialogAction(stringResource(R.string.common_save), enabled = good, busy = saving, onClick = save),
        ),
    ) {
        val window = LocalWindowInfo.current
        LaunchedEffect(window) {
            // The keyboard only comes to a window that is in front.
            snapshotFlow { window.isWindowFocused }.first { it }
            focus.requestFocus()
        }
        AField(
            value = name,
            onValueChange = {
                name = it.upTo(NAME_MOST)
                error = null
            },
            label = stringResource(R.string.detail_name),
            error = error?.let { stringResource(it) },
            imeAction = ImeAction.Done,
            onImeAction = save,
            focusRequester = focus,
        )
    }
}
