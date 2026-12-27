package io.beebeeb.twofa.groups

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ARowLine
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpItem

/** The codes that are not in this group yet, to choose from. */
@Composable
fun AddToGroupScreen(app: AppModel, nav: Nav, groupId: String) {
    val codes by app.list.collectAsStateWithLifecycle()
    val group = codes?.group(groupId)
    val gone = codes != null && group == null
    LaunchedEffect(gone) { if (gone) { app.say(R.string.common_group_gone); nav.back() } }

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var saving by remember { mutableStateOf(false) }

    val others = codes?.all.orEmpty().filter { it.groupId != groupId }
    // Only what is still here: a sync can have changed something.
    val ids = others.map { it.id }.filter { it in chosen }

    val add: () -> Unit = {
        if (ids.isNotEmpty() && !saving) {
            saving = true
            scope.launch {
                try {
                    app.changing { it.setGroup(ids, groupId) }
                    nav.back()
                    return@launch
                } catch (e: OtpException) {
                    app.sayFailed(e, app.goneOf(groupId))
                } catch (_: VaultClosed) {
                    app.sayFailed()
                }
                saving = false
            }
        }
    }

    AScreen(
        bar = {
            ABar(title = stringResource(R.string.detail_add_codes), sub = group?.name, scrolled = list.canScrollBackward, onClose = nav::back)
        },
        bottom = if (others.isEmpty()) {
            null
        } else {
            {
                AActions {
                    ABtn(
                        if (ids.isEmpty()) stringResource(R.string.detail_add_codes) else pluralStringResource(R.plurals.detail_add_count, ids.size, ids.size),
                        onClick = add,
                        enabled = ids.isNotEmpty(),
                        busy = saving,
                        full = true,
                    )
                }
            }
        },
        snackbar = LocalMessages.current,
        scroll = null,
    ) {
        when {
            group == null -> Unit
            others.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.weight(1f))
                AEmpty(
                    AkIcon.Folder,
                    stringResource(if (codes?.all.isNullOrEmpty()) R.string.detail_no_codes else R.string.detail_all_in_group),
                )
                Spacer(Modifier.weight(1f))
            }
            else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                itemsIndexed(others, key = { _, item -> item.id }) { i, item ->
                    ARowLine(line = i > 0) {
                        ChoiceRow(item, on = item.id in chosen) { on ->
                            chosen = ArrayList(if (on) chosen + item.id else chosen - item.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(item: OtpItem, on: Boolean, onChange: (Boolean) -> Unit) {
    ARow(
        item.service,
        Modifier.toggleable(value = on, role = Role.Checkbox, onValueChange = onChange),
        lead = ALead.Custom { CodeTile(item) },
        sub = item.account.ifBlank { null },
        trailing = {
            // The row is what is pressed; this is only the picture.
            Checkbox(
                checked = on,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = Ak.colors.ink, uncheckedColor = Ak.colors.ink3, checkmarkColor = Ak.colors.onInk),
            )
        },
    )
}
