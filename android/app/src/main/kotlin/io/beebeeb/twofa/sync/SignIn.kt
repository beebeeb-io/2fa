package io.beebeeb.twofa.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import io.beebeeb.twofa.Leaving
import io.beebeeb.twofa.PhoneSettings
import io.beebeeb.twofa.account.AccountGate
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.VaultBox
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.beebeeb_uniffi.OtpAccountRisk
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpSyncOutcome

/** What the screens still have to ask, for as long as the app runs. */
internal object Questions {
    /** The person is signing in to get the codes, or to have them on another phone too: sync goes on by itself and nothing is asked. */
    @Volatile
    var signInIsForCodes = false

    /** Somebody signed in: "Sync your codes with this account?" Null: this run of the app does not know, and what is stored counts. */
    val syncThese = MutableStateFlow<Boolean?>(null)

    /** The codes here belong to another account: the switch on the page Sync asks before they go to this one too. */
    val openSync = MutableStateFlow(false)

    /** "Keep your codes on this phone?" was answered. Known here at once, and also on a phone that has no room to write it down. */
    val leavingAnswered = MutableStateFlow(false)
}

/** While this is on the screen, a sign-in is for the codes, or for the account only. */
@Composable
fun SignInIsFor(codes: Boolean) = DisposableEffect(codes) {
    Questions.signInIsForCodes = codes
    onDispose { Questions.signInIsForCodes = false }
}

/** After signing in, before the screens of the app show. */
internal suspend fun afterSignIn(userId: String, vault: VaultBox, settings: PhoneSettings, gate: AccountGate) {
    settings.setLeaving(null)
    // Signing out did not work, or a session that no longer counted was made new: everything is as it was.
    if ((gate.who.value as? Who.SignedIn)?.userId == userId) return
    val forCodes = Questions.signInIsForCodes
    // Until this sign-in is shown, [Who] still says why nobody was signed in. The account of these codes was deleted: sync went off by itself then.
    val accountWasGone = (gate.who.value as? Who.SignedOut)?.accountGone == true
    val opened: suspend (VaultState.Open) -> Unit = { state ->
        val sync = state.view.sync
        val before = sync.userId
        when {
            // The codes of another account never move over by themselves. The switch asks.
            before != null && before != userId -> {
                val wasOn = sync.on
                if (wasOn) vault.change { it.syncOff() }
                val nothingHere = state.view.snapshot.run { items.isEmpty() && trash.isEmpty() }
                when {
                    // Nothing here belongs to the other account.
                    nothingHere && forCodes -> vault.change { it.syncOn(userId) }
                    nothingHere -> {
                        Questions.syncThese.value = true
                        settings.setAskSync(true)
                    }
                    // Who came for the codes, or had them synced, sees the switch. Also when that account is deleted.
                    forCodes || wasOn || accountWasGone -> Questions.openSync.value = true
                }
            }
            sync.on -> Unit
            forCodes -> vault.change { it.syncOn(userId) }
            else -> {
                Questions.syncThese.value = true
                settings.setAskSync(true)
            }
        }
    }
    try {
        when (val state = vault.state.first { it != VaultState.Opening }) {
            // Codes that nobody can open make room for those of the account. The old file stays beside them.
            is VaultState.Closed -> if (forCodes) {
                if (vault.startOver(keepOld = true)) {
                    vault.change { it.syncOn(userId) }
                } else {
                    // The key answered after all: the codes are there. They follow the same rules as any open vault.
                    (vault.state.value as? VaultState.Open)?.let { opened(it) }
                }
            }
            is VaultState.Open -> opened(state)
            VaultState.Opening -> Unit
        }
    } catch (_: OtpException) {
        // The page Sync has the switch.
    } catch (_: VaultClosed) {
    }
}

/**
 * Just before signing out, while the session still works: one last sync, and what the question afterwards has to know. There are only a few
 * seconds for it.
 */
internal suspend fun rememberLeaving(vault: VaultBox, sync: SyncRunner, settings: PhoneSettings, userId: String?) {
    val last = withTimeoutOrNull(LAST_SYNC) { sync.run() }
    val view = (vault.state.value as? VaultState.Open)?.view ?: return
    if (view.snapshot.items.isEmpty() && view.snapshot.trash.isEmpty()) return
    Questions.leavingAnswered.value = false
    val state = view.sync
    val refused = when (state.outcome) {
        is OtpSyncOutcome.NotEnabled, is OtpSyncOutcome.ReadOnly, is OtpSyncOutcome.KeyChanged, is OtpSyncOutcome.EmptiedElsewhere -> true
        else -> false
    }
    settings.setLeaving(
        Leaving(
            waiting = state.waiting.toInt(),
            // Codes that sync with another account, or that are being taken off this one, do not count as being there.
            onAccount = state.on && userId != null && state.userId == userId && state.lastSyncedMs != null && !refused && !sync.removing.value,
            onlyCopy = view.risk is OtpAccountRisk.NoOtherCopy,
            // Turning sync off leaves the codes on the account. Core forgets the time when they were taken off it, or when the account was emptied.
            copyThere = !state.on && state.lastSyncedMs != null && userId != null && state.userId == userId,
            // Offline, too slow or refused: then nobody knows what another device did to the account since.
            checked = last is OtpSyncOutcome.UpToDate || last is OtpSyncOutcome.LimitReached,
        ),
    )
}

/** Signing out waits 5 seconds for this app. */
private val LAST_SYNC = 3_500.milliseconds
