package io.beebeeb.twofa.sync

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARing
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASwitchRow
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.GatePage
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.codes.PullToSync
import io.beebeeb.twofa.settings.moment
import io.beebeeb.twofa.settings.rememberSlowNow
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.vault.VaultView
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpPassOutcome
import uniffi.beebeeb_uniffi.OtpSyncOutcome
import uniffi.beebeeb_uniffi.OtpSyncState

private enum class Ask { TurnOff, Remove, OtherAccount }

/** The codes on the person's other phone, through the account, and the switch for the codes from Beebeeb Pass. */
@Composable
fun SyncScreen(app: AppModel, nav: Nav) {
    val who by app.gate.who.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    val signIn = { nav.go(Route.SignIn()) }

    PullToSync(app) {
        AScreen(bar = { ABar(title = stringResource(R.string.settings_sync), onBack = nav::back) }, snackbar = LocalMessages.current) {
            val now = view
            val person = who as? Who.SignedIn
            when {
                who == Who.Loading -> Unit
                person == null && now?.sync?.on != true -> {
                    Spacer(Modifier.weight(1f))
                    AEmpty(
                        icon = AkIcon.Sync,
                        title = stringResource(R.string.settings_sync_out_title),
                        text = stringResource(R.string.settings_sync_out_text),
                        action = { ABtn(stringResource(R.string.settings_sync_out_action), signIn) },
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.settings_sync_always),
                        Modifier.fillMaxWidth().padding(horizontal = AkSize.gutter, vertical = 16.dp),
                        style = Ak.type.sub,
                        color = Ak.colors.sub,
                        textAlign = TextAlign.Center,
                    )
                }
                now != null -> SyncSettings(app, nav, now, person, signIn)
            }
        }
    }
}

@Composable
private fun SyncSettings(app: AppModel, nav: Nav, view: VaultView, person: Who.SignedIn?, signIn: () -> Unit) {
    val sync = view.sync
    val outcome = sync.outcome
    val syncing by app.sync.busy.collectAsStateWithLifecycle()
    val now by rememberSlowNow()
    var ask by rememberSaveable { mutableStateOf<Ask?>(null) }
    var proving by rememberSaveable { mutableStateOf(false) }
    var again by rememberSaveable { mutableStateOf(false) }
    // Somebody can leave this page, or turn the phone, while the server is asked. Then nothing here can ask again, and the message says it.
    val left = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) { onDispose { left[0] = true } }
    val removing by app.sync.removing.collectAsStateWithLifecycle()

    val readOnly = sync.on && outcome is OtpSyncOutcome.ReadOnly
    // The server says so on every try, so while it is on the app finds out by itself that sync has opened.
    val notOpen = sync.on && person != null && outcome is OtpSyncOutcome.NotEnabled
    val codes = view.snapshot.items.size
    // For another account the Trash counts too: it goes along.
    val here = if (codes > 0) codes else view.snapshot.trash.size

    fun turnOn() {
        app.viewModelScope.launch { if (!app.sync.turnOn()) app.sayFailed() }
    }

    SyncBanner(nav, sync, signedIn = person != null, notOpen, signIn)

    val always = stringResource(R.string.settings_sync_always)
    val more = sync.on && person != null && !notOpen
    val hasCard = sync.on && (person == null || notOpen || outcome is OtpSyncOutcome.SignedOut || outcome is OtpSyncOutcome.ReadOnly ||
        outcome is OtpSyncOutcome.LimitReached || outcome is OtpSyncOutcome.KeyChanged)
    AGroup(footer = if (more) null else always, first = !hasCard) {
        item {
            ASwitchRow(
                title = stringResource(R.string.settings_sync),
                checked = sync.on && !notOpen,
                onCheckedChange = { on ->
                    when {
                        !on -> ask = Ask.TurnOff
                        person == null -> signIn()
                        sync.userId.let { it != null && it != person.userId } && here > 0 -> ask = Ask.OtherAccount
                        else -> turnOn()
                    }
                },
                lead = ALead.Tile(AkIcon.Sync),
                enabled = !notOpen && !removing,
            )
        }
        if (sync.on && !notOpen) {
            item {
                val last = sync.lastSyncedMs
                ARow(
                    title = if (last == null) stringResource(R.string.settings_sync_never) else stringResource(R.string.settings_sync_last, moment(last, now, justNow = true)),
                    lead = ALead.Tile(AkIcon.Clock),
                    value = pluralStringResource(R.plurals.settings_sync_codes, codes, codes),
                    wrap = true,
                )
            }
        }
    }
    if (more) {
        AGroup(footer = always) {
            if (!readOnly) {
                item {
                    ARow(
                        stringResource(R.string.settings_sync_now),
                        lead = ALead.Tile(AkIcon.Refresh),
                        trailing = if (syncing) ({ ARing(size = 20.dp) }) else null,
                        enabled = !syncing,
                        onClick = {
                            app.viewModelScope.launch {
                                val end = app.sync.run()
                                when {
                                    // Signed out, or sync went off: the page itself says so.
                                    end == null -> if (app.view.value?.sync?.on == true && app.gate.who.value is Who.SignedIn) app.sayFailed()
                                    end.isOffline -> app.say(R.string.settings_sync_later)
                                    end is OtpSyncOutcome.Trouble -> app.sayFailed()
                                }
                            }
                        },
                    )
                }
            }
            item {
                ARow(
                    stringResource(R.string.settings_sync_remove),
                    lead = ALead.Tile(AkIcon.Trash),
                    trailing = if (removing) ({ ARing(size = 20.dp) }) else null,
                    danger = true,
                    enabled = !removing,
                    wrap = true,
                    onClick = { ask = Ask.Remove },
                )
            }
        }
    }

    if (person != null) PassCodes(app, view, person)

    val close = { ask = null }
    when (ask) {
        Ask.TurnOff -> Question(
            title = stringResource(R.string.settings_sync_off_title),
            text = stringResource(R.string.settings_sync_off_text),
            action = stringResource(R.string.settings_sync_off_action),
            onClose = close,
        ) {
            app.viewModelScope.launch {
                // The switch waits while the codes are being taken off the account.
                if (removing || !app.sync.turnOff()) {
                    if (!removing) app.sayFailed()
                }
            }
        }
        Ask.Remove -> Question(
            title = stringResource(R.string.settings_sync_remove_title),
            text = stringResource(R.string.settings_sync_remove_text),
            action = stringResource(R.string.settings_remove),
            danger = true,
            onClose = close,
        ) {
            again = false
            proving = true
        }
        Ask.OtherAccount -> if (person != null) {
            Question(
                title = pluralStringResource(R.plurals.settings_sync_other_title, here, here, person.email),
                text = stringResource(R.string.settings_sync_other_text),
                action = stringResource(R.string.settings_sync_other_action),
                onClose = close,
                onYes = ::turnOn,
            )
        }
        null -> Unit
    }
    if (proving) {
        app.gate.Confirm(
            title = stringResource(R.string.settings_sync_remove),
            again = again,
            onToken = { token ->
                proving = false
                app.viewModelScope.launch {
                    val end = app.removeFromAccount(token, sendAgain = false)
                    // The proof was too old or used already: ask again for the same choice. A second refusal is an ordinary error.
                    if (end == RemoveResult.ProofIsOver) {
                        if (again || left[0]) app.sayFailed() else {
                            again = true
                            proving = true
                        }
                    }
                }
            },
            onCancel = { proving = false },
        )
    }
}

/** The switch for the codes from Beebeeb Pass. It stands apart from sync: those codes are only read, also when sync is off or not open. */
@Composable
private fun PassCodes(app: AppModel, view: VaultView, person: Who.SignedIn) {
    val phone by app.phone.collectAsStateWithLifecycle()
    val reading by app.pass.busy.collectAsStateWithLifecycle()
    val outcome by app.pass.outcome.collectAsStateWithLifecycle()
    val on = phone?.fromPass ?: return
    val wasRead = view.snapshot.passUserId == person.userId
    val codes = view.snapshot.fromPass.size

    AGroup(footer = stringResource(R.string.settings_pass_text)) {
        item {
            ASwitchRow(
                title = stringResource(R.string.settings_pass),
                checked = on,
                // Reading them, or taking them off this phone, follows from the choice.
                onCheckedChange = { wanted -> app.choose { setFromPass(wanted) } },
                lead = ALead.Tile(AkIcon.Key),
            )
        }
        if (on) {
            item {
                ARow(
                    title = stringResource(R.string.codes_from_pass),
                    lead = ALead.Tile(AkIcon.Otp),
                    value = when {
                        wasRead && codes == 0 -> stringResource(R.string.settings_pass_none)
                        wasRead -> pluralStringResource(R.plurals.settings_sync_codes, codes, codes)
                        !reading && outcome.let { it != null && it !is OtpPassOutcome.UpToDate } -> stringResource(R.string.settings_pass_not_read)
                        else -> null
                    },
                    trailing = if (!wasRead && reading) ({ ARing(size = 20.dp) }) else null,
                    wrap = true,
                )
            }
        }
    }
}

/** Removes the codes from the account and says what went wrong. [RemoveResult.ProofIsOver] is left to the screen, which asks again once. */
internal suspend fun AppModel.removeFromAccount(token: String, sendAgain: Boolean): RemoveResult {
    val end = sync.removeFromAccount(token, sendAgain)
    when (end) {
        RemoveResult.Done -> Unit
        RemoveResult.SignedOut -> say(R.string.settings_sync_paused)
        RemoveResult.Offline -> say(R.string.common_offline)
        RemoveResult.Frozen -> say(R.string.settings_sync_frozen)
        RemoveResult.ProofIsOver -> Unit
        RemoveResult.Failed -> sayFailed()
    }
    return end
}

/** What stands between the codes and the account, when there is something. */
@Composable
private fun SyncBanner(nav: Nav, sync: OtpSyncState, signedIn: Boolean, notOpen: Boolean, signIn: () -> Unit) {
    if (!sync.on) return
    val outcome = sync.outcome
    when {
        !signedIn || outcome is OtpSyncOutcome.SignedOut -> ABanner(
            title = null,
            text = stringResource(R.string.settings_sync_paused),
            icon = AkIcon.Sync,
            action = ATextAction(stringResource(R.string.settings_sign_in), onClick = signIn),
        )
        notOpen -> ABanner(title = null, text = stringResource(R.string.settings_sync_not_open), icon = AkIcon.Info)
        outcome is OtpSyncOutcome.ReadOnly && outcome.reason == FROZEN -> ABanner(title = null, text = stringResource(R.string.settings_sync_frozen), icon = AkIcon.Info)
        outcome is OtpSyncOutcome.ReadOnly -> ABanner(
            title = null,
            text = stringResource(R.string.settings_sync_no_plan),
            icon = AkIcon.Info,
            action = ATextAction(stringResource(R.string.settings_sync_plan_action), main = true) { nav.go(Route.Account(GatePage.Plan.name)) },
        )
        outcome is OtpSyncOutcome.LimitReached -> ABanner(title = null, text = stringResource(R.string.settings_sync_limit), icon = AkIcon.Warn)
        outcome is OtpSyncOutcome.KeyChanged -> ABanner(
            title = null,
            text = stringResource(R.string.settings_key_title),
            icon = AkIcon.Key,
            action = ATextAction(stringResource(R.string.settings_sync_details)) { nav.go(Route.MasterKeyChanged) },
        )
    }
}

@Composable
private fun Question(title: String, text: String, action: String, onClose: () -> Unit, danger: Boolean = false, onYes: () -> Unit) = ADialog(
    title = title,
    onDismiss = onClose,
    text = text,
    actions = listOf(
        ADialogAction(stringResource(R.string.common_cancel), onClick = onClose),
        ADialogAction(action, danger = danger) {
            onClose()
            onYes()
        },
    ),
)

/** What the server says while the account is frozen. */
private const val FROZEN = "account_frozen"
