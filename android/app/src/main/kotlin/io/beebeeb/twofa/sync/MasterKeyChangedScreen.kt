package io.beebeeb.twofa.sync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.AActions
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
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.ui.LocalMessages
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpSyncOutcome

/** The codes on the account were locked with another master key. Waiting is the safe answer, so nothing here is yellow. */
@Composable
fun MasterKeyChangedScreen(app: AppModel, nav: Nav) {
    val view by app.view.collectAsStateWithLifecycle()
    val who by app.gate.who.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf(false) }
    var proving by rememberSaveable { mutableStateOf(false) }
    var again by rememberSaveable { mutableStateOf(false) }
    // Somebody can leave this page, or turn the phone, while the server is asked. Then nothing here can ask again, and the message says it.
    val left = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) { onDispose { left[0] = true } }
    val busy by app.sync.removing.collectAsStateWithLifecycle()

    val over = who is Who.SignedOut || view?.sync?.let { sync ->
        !sync.on || when (sync.outcome) {
            null, is OtpSyncOutcome.KeyChanged, is OtpSyncOutcome.Trouble -> false
            else -> true
        }
    } == true
    // While the codes are being replaced the end of that closes it.
    LaunchedEffect(over, busy) { if (over && !busy) nav.back() }

    val later = {
        app.masterKeyChangedLater()
        nav.back()
    }
    BackHandler(onBack = later)
    AScreen(
        bottom = {
            AActions {
                ABtn(stringResource(R.string.settings_not_now), later, kind = ABtnKind.Tonal, enabled = !busy, full = true)
                when {
                    view == null -> Unit
                    view?.snapshot?.items?.isNotEmpty() == true ->
                        ABtn(stringResource(R.string.settings_key_replace), { asking = true }, kind = ABtnKind.DangerText, busy = busy, full = true)
                    else -> ABtn(stringResource(R.string.settings_key_restore), { nav.go(Route.Restore) }, kind = ABtnKind.Text, full = true)
                }
            }
        },
        snackbar = LocalMessages.current,
    ) {
        Spacer(Modifier.weight(1f))
        AResult(title = stringResource(R.string.settings_key_title), icon = AkIcon.Key, text = stringResource(R.string.settings_key_text))
        Spacer(Modifier.weight(1f))
    }

    if (asking) {
        ADialog(
            title = stringResource(R.string.settings_key_ask),
            onDismiss = { asking = false },
            actions = listOf(
                ADialogAction(stringResource(R.string.common_cancel)) { asking = false },
                ADialogAction(stringResource(R.string.settings_key_ask_action), danger = true) {
                    asking = false
                    again = false
                    proving = true
                },
            ),
        )
    }
    if (proving) {
        app.gate.Confirm(
            title = stringResource(R.string.settings_key_proof),
            again = again,
            onToken = { token ->
                proving = false
                app.viewModelScope.launch {
                    when (app.removeFromAccount(token, sendAgain = true)) {
                        RemoveResult.Done -> nav.back()
                        // The proof was too old or used already: ask again for the same choice. A second refusal is an ordinary error.
                        RemoveResult.ProofIsOver -> if (again || left[0]) app.sayFailed() else {
                            again = true
                            proving = true
                        }
                        RemoveResult.SignedOut, RemoveResult.Offline, RemoveResult.Frozen, RemoveResult.Failed -> Unit
                    }
                }
            },
            onCancel = { proving = false },
        )
    }
}
