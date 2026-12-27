package io.beebeeb.twofa.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AField
import io.beebeeb.kit.AFieldKind
import io.beebeeb.kit.AFields
import io.beebeeb.kit.ANote
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ATextAction
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.NAME_MOST
import io.beebeeb.twofa.ui.NOTE_MOST
import io.beebeeb.twofa.ui.upTo
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpDetails
import uniffi.beebeeb_uniffi.OtpException

/** The texts and the group of a code. Its key can't be changed. */
@Composable
fun EditCodeScreen(app: AppModel, nav: Nav, id: String) {
    val list by app.list.collectAsStateWithLifecycle()
    val item = list?.find(id)
    val gone = list != null && item == null
    LaunchedEffect(gone) { if (gone) { app.say(R.string.common_code_gone); nav.back() } }

    // Null: not touched. Such a field keeps what a sync may bring in the meantime.
    var service by rememberSaveable { mutableStateOf<String?>(null) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    var groupTouched by rememberSaveable { mutableStateOf(false) }
    var newGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    val groupId = if (groupTouched) newGroup else item?.groupId
    val ready = item != null && (service ?: item.service).isNotBlank() && !saving

    val save: () -> Unit = {
        if (item != null && ready) {
            saving = true
            val before = item
            val newService = service?.trim()
            val newAccount = account?.trim()
            val newNote = note?.trim()
            val moved = groupTouched
            val toGroup = newGroup
            scope.launch {
                try {
                    app.changing { vault ->
                        // A sync that is still busy stores before this screen hears of it: what was not touched here keeps what the vault holds now.
                        val now = vault.snapshot().items.find { it.id == id } ?: before
                        vault.edit(
                            id,
                            OtpDetails(
                                service = newService ?: now.service,
                                account = newAccount ?: now.account,
                                note = newNote ?: now.note,
                                groupId = if (moved) toGroup else now.groupId,
                                favorite = now.favorite,
                            ),
                        )
                    }
                    nav.back()
                    return@launch
                } catch (e: OtpException) {
                    app.sayFailed(e)
                } catch (_: VaultClosed) {
                    app.sayFailed()
                }
                saving = false
            }
        }
    }

    AScreen(
        bar = {
            ABar(
                title = stringResource(R.string.common_edit),
                onClose = nav::back,
                textAction = ATextAction(stringResource(R.string.common_save), enabled = ready, main = true, onClick = save),
            )
        },
        snackbar = LocalMessages.current,
    ) {
        if (item == null) return@AScreen
        Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), contentAlignment = Alignment.Center) { CodeTile(item, size = 72.dp) }
        AFields {
            AField(
                value = service ?: item.service,
                onValueChange = { text -> service = text.upTo(NAME_MOST).takeIf { it != item.service } },
                label = stringResource(R.string.detail_service),
            )
            AField(
                value = account ?: item.account,
                onValueChange = { text -> account = text.upTo(NAME_MOST).takeIf { it != item.account } },
                label = stringResource(R.string.detail_account),
                kind = AFieldKind.Username,
            )
            AField(
                value = note ?: item.note,
                onValueChange = { text -> note = text.upTo(NOTE_MOST).takeIf { it != item.note } },
                label = stringResource(R.string.detail_note),
                // One with more than one line keeps them, also one that was just pasted.
                singleLine = '\n' !in (note ?: item.note),
                imeAction = ImeAction.Done,
            )
            GroupField(list?.group(groupId)?.name ?: stringResource(R.string.detail_none)) {
                focus.clearFocus()
                picking = true
            }
        }
        ANote(stringResource(R.string.detail_edit_key))
    }

    if (picking && item != null) {
        GroupPickerSheet(
            app = app,
            selected = groupId,
            onPick = {
                picking = false
                newGroup = it
                groupTouched = true
            },
            onDismiss = { picking = false },
        )
    }
}
