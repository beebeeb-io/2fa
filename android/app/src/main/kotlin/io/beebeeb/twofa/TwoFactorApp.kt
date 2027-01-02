package io.beebeeb.twofa

import android.app.Application
import io.beebeeb.twofa.account.AccountGate
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.sync.PassRunner
import io.beebeeb.twofa.sync.Questions
import io.beebeeb.twofa.sync.SyncRunner
import io.beebeeb.twofa.sync.rememberLeaving
import io.beebeeb.twofa.ui.Copy
import io.beebeeb.twofa.vault.VaultBox
import io.beebeeb.twofa.vault.VaultState
import io.beebeeb.twofa.widget.WidgetUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The parts that live as long as the app. The screens reach them through [AppModel]. */
class TwoFactorApp : Application() {
    /** Work that goes on when a screen goes away. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: PhoneSettings
        private set
    lateinit var vault: VaultBox
        private set
    lateinit var copy: Copy
        private set
    lateinit var gate: AccountGate
        private set
    lateinit var sync: SyncRunner
        private set
    lateinit var pass: PassRunner
        private set

    /** Links with a code that another app opened, for [AppModel]. In memory only: a setup key is in them. */
    val links = Channel<String>(Channel.CONFLATED)

    override fun onCreate() {
        super.onCreate()
        settings = PhoneSettings(this, scope)
        vault = VaultBox(this, scope)
        copy = Copy(this, scope)
        sync = SyncRunner(this, scope, vault, settings) { gate }
        pass = PassRunner(this, scope, vault, settings) { gate }
        gate = AccountGate(
            app = this,
            scope = scope,
            onSignedIn = { userId -> sync.signedIn(userId) },
            onSignOut = { rememberLeaving(vault, sync, settings, (gate.who.value as? Who.SignedIn)?.userId) },
        )
        scope.launch { vault.open() }
        scope.launch {
            gate.who.collect { who ->
                vault.accountEmail = (who as? Who.SignedIn)?.email
                if (who is Who.SignedOut) {
                    Questions.syncThese.value = false
                    Questions.openSync.value = false
                    settings.setAskSync(false)
                }
                // Only who chose to sign out is asked about the codes. After a session that ended otherwise they just stay.
                if (who is Who.SignedIn || who is Who.SignedOut && !who.byChoice) settings.setLeaving(null)
                // Signed out here by the person, or the account is gone: sync is over. After a session that ended otherwise it stays on, and the banner says that it is paused.
                if (who is Who.SignedOut && (who.byChoice || who.accountGone)) {
                    vault.state.first { it != VaultState.Opening }
                    endSync()
                }
            }
        }
        sync.start()
        pass.start()
        // The widgets on the home screen follow the codes from every start of the app, not only when Android asks them to draw.
        WidgetUpdates.ensure(this)
    }

    /** Signed out here by the person, or the account is gone: sync is over. Asked again when the vault opens later. */
    internal suspend fun endSync() {
        val open = vault.state.value as? VaultState.Open ?: return
        // Somebody can have signed in again while the vault was opening.
        val over = (gate.who.value as? Who.SignedOut)?.let { it.byChoice || it.accountGone } == true
        if (open.view.sync.on && over) sync.leave()
    }
}
