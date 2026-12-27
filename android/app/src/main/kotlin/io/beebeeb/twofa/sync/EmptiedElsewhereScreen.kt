package io.beebeeb.twofa.sync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.ALinkText
import io.beebeeb.kit.AResult
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.GatePage
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberProof
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpAccountRisk
import uniffi.beebeeb_uniffi.OtpSyncOutcome

/** The account was emptied on another device. This has to be answered: back does nothing. */
@Composable
fun EmptiedElsewhereScreen(app: AppModel, nav: Nav) {
    val view by app.view.collectAsStateWithLifecycle()
    val who by app.gate.who.collectAsStateWithLifecycle()
    val proof = rememberProof(app)
    var busy by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var ownCode by rememberSaveable { mutableStateOf(false) }

    // A run that did not get through says nothing about the question. After "Remove them here too" there is no outcome, and that is an answer.
    val over = view?.sync?.let { sync ->
        !sync.on || when (sync.outcome) {
            is OtpSyncOutcome.EmptiedElsewhere, is OtpSyncOutcome.Trouble, is OtpSyncOutcome.SignedOut, is OtpSyncOutcome.NotEnabled -> false
            else -> true
        }
    } == true
    // Answered, or the account was filled again in the meantime.
    LaunchedEffect(over) { if (over) nav.back() }

    fun answer(keep: Boolean) {
        if (busy) return
        busy = true
        app.viewModelScope.launch {
            val done = app.sync.answerEmptied(keep)
            if (!done) app.sayFailed() else if (!keep) app.vault.dropOld()
            busy = false
        }
    }

    BackHandler { }
    AScreen(
        bottom = {
            AActions {
                ALinkText(
                    text = stringResource(R.string.settings_emptied_password),
                    link = stringResource(R.string.settings_emptied_password_link),
                    onClick = {
                        when (who) {
                            Who.Loading -> Unit
                            // The page about the password needs somebody who is signed in. After that this question is here again.
                            is Who.SignedOut -> nav.go(Route.SignIn())
                            is Who.SignedIn -> nav.go(Route.Account(GatePage.Password.name))
                        }
                    },
                    modifier = Modifier.heightIn(min = AkSize.touch).wrapContentHeight(),
                    style = Ak.type.sub.copy(textAlign = TextAlign.Center),
                )
                ABtn(stringResource(R.string.settings_emptied_keep), { answer(keep = true) }, enabled = !busy, full = true)
                ABtn(
                    stringResource(R.string.settings_emptied_remove),
                    { if (view?.risk is OtpAccountRisk.NoOtherCopy) ownCode = true else asking = true },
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
            title = stringResource(R.string.settings_emptied_title),
            icon = AkIcon.CloudOff,
            tone = AkTone.Amber,
            text = stringResource(R.string.settings_emptied_text),
        )
        Spacer(Modifier.weight(1f))
    }

    val deleteForever = stringResource(R.string.settings_delete_proof)
    val remove = stringResource(R.string.settings_remove)
    val prove = { proof.ask(deleteForever, plainAction = remove, danger = true) { answer(keep = false) } }
    if (asking) {
        ADialog(
            title = stringResource(R.string.settings_emptied_ask),
            onDismiss = { asking = false },
            text = stringResource(R.string.settings_emptied_ask_text),
            actions = listOf(
                ADialogAction(stringResource(R.string.common_cancel)) { asking = false },
                ADialogAction(remove, danger = true) {
                    asking = false
                    prove()
                },
            ),
        )
    }
    if (ownCode) OwnCodeQuestion(app, nav, onClose = { ownCode = false }, onKeep = { answer(keep = true) }, onRemove = prove)
}
