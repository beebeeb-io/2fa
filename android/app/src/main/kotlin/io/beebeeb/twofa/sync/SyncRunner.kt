package io.beebeeb.twofa.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.beebeeb.twofa.PhoneSettings
import io.beebeeb.twofa.account.AccountGate
import io.beebeeb.twofa.account.CannotReach
import io.beebeeb.twofa.account.OtherAccount
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.VaultBox
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.AuthHttpResponse
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpSyncOutcome
import uniffi.beebeeb_uniffi.OtpSyncRun
import uniffi.beebeeb_uniffi.OtpSyncState
import uniffi.beebeeb_uniffi.OtpSyncStep

/**
 * How emptying the account ended. [SignedOut]: the session is over, or it is not of the account these codes sync with. [Frozen]: the account
 * takes no changes, also not this one.
 */
enum class RemoveResult { Done, SignedOut, Offline, Frozen, Failed }

/**
 * Decides when to sync; what a sync does is core's. It runs when the app comes to the front, 2 seconds after a change, when the network is
 * back, when the server says that something changed, when the person asks, every minute while the app is in front, and once more when it goes
 * away with something to send. Never without an account and never when it is off. Failing without internet is silent: the next moment tries
 * again.
 */
@OptIn(FlowPreview::class)
class SyncRunner(
    private val context: Context,
    private val scope: CoroutineScope,
    private val vault: VaultBox,
    private val settings: PhoneSettings,
    private val gate: () -> AccountGate,
) {
    private val oneAtATime = Mutex()

    private val running = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = running.asStateFlow()

    private val emptying = MutableStateFlow(false)
    /** The codes are being taken off the account. Until that is over nobody turns sync off. */
    val removing: StateFlow<Boolean> = emptying.asStateFlow()

    /** Call once, when the app has made its parts. */
    fun start() {
        val gate = gate()
        scope.launch { vault.changes.debounce(AFTER_CHANGE).collect { run() } }
        scope.launch(Dispatchers.Main.immediate) {
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Only for who syncs: nobody else gets a connection to our server.
                try {
                    combine(gate.who, vault.state) { who, _ -> who is Who.SignedIn && isOn }
                        .distinctUntilChanged()
                        .collectLatest { on -> if (on) whileInFront(gate) }
                } finally {
                    // Android gives a few seconds. A run that does not make it is dropped: nothing is lost.
                    if (state?.let { it.on && it.waiting > 0u } == true) scope.launch { run() }
                }
            }
        }
    }

    private suspend fun whileInFront(gate: AccountGate) = withContext(Dispatchers.Default) {
        launch { gate.recordsChanged.collect { run() } }
        launch { networkBack { launch { run() } } }
        while (true) {
            run()
            delay(EVERY)
        }
    }

    /** One sync, or null when there was none. Asked while one is running, it waits and runs once more. */
    suspend fun run(): OtpSyncOutcome? = oneAtATime.withLock {
        if (!isOn || gate().who.value !is Who.SignedIn) return@withLock null
        running.value = true
        try {
            val outcome = runOnce()
            val view = (vault.state.value as? VaultState.Open)?.view
            // The codes came in from the account, so the file this phone could not open is not needed any more. Sync can be off by now: this
            // phone had emptied the account itself.
            if (outcome is OtpSyncOutcome.UpToDate && view != null && view.sync.on && view.snapshot.items.isNotEmpty()) vault.dropOld()
            outcome
        } finally {
            running.value = false
        }
    }

    /** What core knows about the sync. Null while the vault is not open. */
    private val state: OtpSyncState? get() = (vault.state.value as? VaultState.Open)?.view?.sync
    private val isOn: Boolean get() = state?.on == true

    /** Only while [oneAtATime] is held. Sync can be off afterwards without a question: this phone had emptied the account and hears it now. */
    private suspend fun runOnce(): OtpSyncOutcome? {
        var made: OtpSyncRun? = null
        try {
            val session = gate().session() ?: return null
            // Also when the app goes away at this moment: a run that nobody closes keeps the next ones out for two minutes.
            withContext(NonCancellable) {
                made = session.use { vault.slow { open -> open.syncRun(it.userId, it.masterKey) } }
            }
            val run = made ?: return null
            var answer: AuthHttpResponse? = null
            while (true) {
                val sent = answer
                answer = null
                when (val step = withContext(Dispatchers.IO) { run.next(sent) }) {
                    is OtpSyncStep.Send -> answer = gate().send(step.request, session.userId)
                    is OtpSyncStep.Wait -> {
                        // The next moment asks again. Until then nobody has to wait for this one.
                        if (step.seconds > LONGEST_WAIT) return OtpSyncOutcome.Trouble("rate_limited")
                        delay(step.seconds.toLong().seconds)
                    }
                    is OtpSyncStep.Done -> {
                        if (step.report.outcome is OtpSyncOutcome.SignedOut) gate().refused(sent)
                        return step.report.outcome
                    }
                }
            }
        } catch (_: CannotReach) {
            // Our own answer. Core never gives this one: an app drops the run instead.
            return OtpSyncOutcome.Trouble("offline")
        } catch (_: OtherAccount) {
            // Somebody else signed in, or nobody is. What waits stays here.
            return null
        } catch (_: OtpException) {
            return null
        } catch (_: VaultClosed) {
            return null
        } finally {
            // Also when the app goes away halfway: what was received is in the vault already.
            withContext(NonCancellable) {
                made?.let { withContext(Dispatchers.IO) { it.close() } }
                vault.reload()
            }
        }
    }

    // On and off

    /** After every sign-in, also the one of somebody who was still signed in here with a session or a key that no longer counted. */
    suspend fun signedIn(userId: String) {
        afterSignIn(userId, vault, settings, gate())
        scope.launch { run() }
    }

    /** The switch. False when nobody is signed in or the vault refuses. */
    suspend fun turnOn(): Boolean {
        val who = gate().who.value as? Who.SignedIn ?: return false
        Questions.syncThese.value = false
        settings.setAskSync(false)
        return tried { vault.change { it.syncOn(who.userId) } }
    }

    /** The switch: the codes stay on this phone and on the account. False when nobody may turn sync off while the codes are being taken off it. */
    suspend fun turnOff(): Boolean {
        if (emptying.value) return false
        return tried { vault.change { it.syncOff() } }
    }

    /**
     * The person signed out here: sync is over, also when the codes were still being taken off the account. Without a session that goes no
     * further, and an answer that is on its way still counts.
     */
    suspend fun leave(): Boolean = tried { vault.change { it.syncOff() } }

    /** The answer to "Your codes were removed from your account". Keeping them turns sync off. */
    suspend fun answerEmptied(keep: Boolean): Boolean = tried { vault.change { it.keepAfterEmptied(keep) } }

    /**
     * Removes the codes from the account. [sendAgain] false: sync goes off and the codes stay here. True: everything on this phone is sent
     * again, in the place of codes that can't be opened here. [token] comes from [AccountGate.Confirm]. When the answer gets lost the run
     * after this one finds out what became of it.
     */
    suspend fun removeFromAccount(token: String, sendAgain: Boolean): RemoveResult {
        emptying.value = true
        try {
            val result = oneAtATime.withLock {
                try {
                    removeNow(token, sendAgain)
                } catch (_: CannotReach) {
                    RemoveResult.Offline
                } catch (_: OtherAccount) {
                    RemoveResult.SignedOut
                } catch (_: OtpException) {
                    RemoveResult.Failed
                } catch (_: VaultClosed) {
                    RemoveResult.Failed
                } finally {
                    withContext(NonCancellable) { vault.reload() }
                }
            }
            scope.launch { run() }
            return result
        } finally {
            emptying.value = false
        }
    }

    private suspend fun removeNow(token: String, sendAgain: Boolean): RemoveResult {
        repeat(READ_AGAIN + 1) { round ->
            if (round == 0 && sendAgain) {
                // The codes there are only given up while they can't be opened here. After a lost answer that is still what the vault says.
                val known = state ?: return RemoveResult.Failed
                if (!known.on) return RemoveResult.Done
                when (known.outcome) {
                    is OtpSyncOutcome.KeyChanged -> Unit
                    is OtpSyncOutcome.SignedOut -> return RemoveResult.SignedOut
                    is OtpSyncOutcome.Trouble, null -> return RemoveResult.Failed
                    else -> return RemoveResult.Done
                }
            }
            if (round > 0) {
                val outcome = runOnce()
                when {
                    // Without a run nobody knows what is on the account, so nothing may be said to be gone.
                    outcome == null -> return RemoveResult.Failed
                    outcome.isOffline -> return RemoveResult.Offline
                    // This run found the account empty: an earlier request had worked, and only its answer was lost.
                    !isOn -> return RemoveResult.Done
                    outcome is OtpSyncOutcome.SignedOut -> return RemoveResult.SignedOut
                    sendAgain && outcome is OtpSyncOutcome.Trouble -> return RemoveResult.Failed
                    sendAgain && outcome !is OtpSyncOutcome.KeyChanged -> return RemoveResult.Done
                }
            }
            val session = gate().session() ?: return RemoveResult.SignedOut
            session.use {
                if (it.userId != state?.userId) return RemoveResult.SignedOut
                try {
                    val request = vault.read { open -> open.removeFromAccountRequest(token, sendAgain) }
                    val answer = gate().send(request, it.userId)
                    if (answer.status.toInt() == 401) {
                        gate().refused(answer)
                        return RemoveResult.SignedOut
                    }
                    if (answer.status.toInt() == 403 && "account_frozen" in answer.bodyJson) return RemoveResult.Frozen
                    vault.read { open -> open.removedFromAccount(it.masterKey, answer, sendAgain) }
                    return RemoveResult.Done
                } catch (_: OtpException.SyncFirst) {
                    // This phone has not read what another one changed. The token still counts after that.
                }
            }
        }
        return RemoveResult.Failed
    }

    private suspend fun tried(work: suspend () -> Unit): Boolean = try {
        work()
        true
    } catch (_: OtpException) {
        false
    } catch (_: VaultClosed) {
        false
    }

    /** Calls [onBack] when the phone gets a connection it may use, until it is cancelled. The first answer of Android is about now, not about coming back. */
    private suspend fun networkBack(onBack: () -> Unit) {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            // Null without a network, and also while Android still blocks it for this app.
            private var known = manager.activeNetwork

            override fun onAvailable(network: Network) {
                // From Android 10 on onBlockedStatusChanged always follows at once, and says whether the app may use it.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) free(network)
            }

            /** On Android 15 and later an app that has just come to the front has a blocked network first, and a free one a moment later. */
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                if (blocked) known = null else free(network)
            }

            override fun onLost(network: Network) {
                known = null
            }

            private fun free(network: Network) {
                if (network != known) onBack()
                known = network
            }
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
        } catch (_: RuntimeException) {
            return
        }
        try {
            awaitCancellation()
        } finally {
            manager.unregisterNetworkCallback(callback)
        }
    }

    private companion object {
        val AFTER_CHANGE = 2.seconds
        val EVERY = 60.seconds
        const val LONGEST_WAIT = 30u
        /** How often emptying the account may start again, because another phone changed it in the meantime. */
        const val READ_AGAIN = 3
    }
}

/** Nothing to say but "later": the next moment tries again. */
internal val OtpSyncOutcome.isOffline: Boolean get() = this is OtpSyncOutcome.Trouble && code == "offline"
