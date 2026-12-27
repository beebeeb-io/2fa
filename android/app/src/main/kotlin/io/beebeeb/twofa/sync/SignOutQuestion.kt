package io.beebeeb.twofa.sync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AResult
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberProof
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpAccountRisk
import uniffi.beebeeb_uniffi.OtpException

/** Right after the person signed out here: do the codes stay on this phone? Nothing is removed until it is answered; closing it is keeping. */
@Composable
fun SignOutQuestion(app: AppModel, nav: Nav) {
    val phone by app.phone.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    // Read once: the answer takes it away while this screen is still closing.
    val leaving = remember { phone?.leaving }
    // Answered, or somebody signed in over it: then there is nothing to ask any more.
    val over = phone != null && phone?.leaving == null
    LaunchedEffect(over) { if (over) nav.back() }
    val proof = rememberProof(app)
    var busy by remember { mutableStateOf(false) }
    var counting by rememberSaveable { mutableStateOf(false) }
    var ownCode by rememberSaveable { mutableStateOf(false) }

    fun answer(keep: Boolean) {
        if (busy) return
        busy = true
        app.viewModelScope.launch {
            if (!(if (keep) app.sync.leave() else eraseAll(app))) {
                busy = false
                return@launch app.sayFailed()
            }
            Questions.leavingAnswered.value = true
            app.settings.setLeaving(null)
            nav.back()
        }
    }

    fun removeUnlessOwnCode() {
        // A backup file that was made since then takes the danger away.
        if (leaving?.onlyCopy != false && view?.risk is OtpAccountRisk.NoOtherCopy) ownCode = true else answer(keep = false)
    }

    // A code can have been added since: the account does not have that one either.
    val waiting = maxOf(leaving?.waiting ?: 0, view?.sync?.waiting?.toInt() ?: 0)
    // Sync has gone off by now. Core forgets the time of the last sync then, when the codes were being taken off the account and no answer came.
    val takenOff = view?.sync?.let { it.userId != null && it.lastSyncedMs == null } == true
    val onAccount = leaving?.onAccount == true && !takenOff
    val deleteForever = stringResource(R.string.settings_delete_proof)
    val delete = stringResource(R.string.settings_delete)
    BackHandler { answer(keep = true) }
    AScreen(
        bar = { ABar(onClose = { answer(keep = true) }) },
        bottom = {
            AActions {
                ABtn(stringResource(R.string.settings_leave_keep), { answer(keep = true) }, enabled = !busy, full = true)
                ABtn(
                    stringResource(R.string.settings_leave_remove),
                    {
                        // What waits is only here, and without a last sync nobody knows what the account still has: then red proves and counts first.
                        // What another device deleted from the account stays in the Trash here, and core doesn't count that as waiting.
                        if (onAccount && leaving?.checked == true && waiting == 0 && view?.snapshot?.trash?.isEmpty() == true) {
                            removeUnlessOwnCode()
                        } else {
                            proof.ask(deleteForever, plainAction = delete, danger = true) { counting = true }
                        }
                    },
                    kind = ABtnKind.DangerText,
                    enabled = !busy,
                    full = true,
                )
            }
        },
        snackbar = LocalMessages.current,
    ) {
        Spacer(Modifier.weight(1f))
        AResult(
            title = stringResource(R.string.settings_leave_title),
            icon = AkIcon.Phone,
            text = when {
                leaving == null -> null
                leaving.copyThere ->
                    if (waiting > 0) pluralStringResource(R.plurals.settings_leave_off_waiting, waiting, waiting) else stringResource(R.string.settings_leave_off)
                !onAccount -> stringResource(R.string.settings_leave_only_here)
                waiting > 0 -> pluralStringResource(R.plurals.settings_leave_waiting, waiting, waiting)
                else -> null
            },
        )
        Spacer(Modifier.weight(1f))
    }

    if (counting) {
        val codes = view?.snapshot?.let { if (it.items.isEmpty()) it.trash.size else it.items.size } ?: 0
        ADialog(
            title = pluralStringResource(R.plurals.settings_delete_count, codes, codes),
            onDismiss = { counting = false },
            actions = listOf(
                ADialogAction(stringResource(R.string.common_cancel)) { counting = false },
                ADialogAction(delete, danger = true) {
                    counting = false
                    removeUnlessOwnCode()
                },
            ),
            text = stringResource(R.string.settings_delete_many_text),
        )
    }
    if (ownCode) {
        OwnCodeQuestion(app, nav, onClose = { ownCode = false }, onKeep = { answer(keep = true) }, onRemove = { answer(keep = false) })
    }
}

/** The last warning, before the code of the person's own Beebeeb account goes while no backup file has it. */
@Composable
internal fun OwnCodeQuestion(app: AppModel, nav: Nav, onClose: () -> Unit, onKeep: () -> Unit, onRemove: () -> Unit) {
    val proof = rememberProof(app)
    val backup = stringResource(R.string.settings_own_code_backup)
    ADialog(
        title = stringResource(R.string.settings_own_code_title),
        onDismiss = onClose,
        text = stringResource(R.string.settings_own_code_text),
        actions = listOf(
            ADialogAction(stringResource(R.string.settings_own_code_remove), danger = true) {
                onClose()
                onRemove()
            },
            ADialogAction(stringResource(R.string.settings_leave_keep)) {
                onClose()
                onKeep()
            },
            // Stays open until it is really the person: the proof belongs to this question.
            ADialogAction(backup) {
                proof.ask(backup) {
                    onClose()
                    nav.go(Route.MakeBackup)
                }
            },
        ),
    )
}

/** Everything on this phone, also an older file that could not be opened. */
private suspend fun eraseAll(app: AppModel): Boolean = try {
    app.changing { it.eraseAll() }
    app.vault.dropOld()
    true
} catch (_: OtpException) {
    false
} catch (_: VaultClosed) {
    false
}
