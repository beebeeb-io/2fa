package io.beebeeb.twofa.sync

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.beebeeb.twofa.PhoneSettings
import io.beebeeb.twofa.PhoneValues
import io.beebeeb.twofa.account.AccountGate
import io.beebeeb.twofa.account.CannotReach
import io.beebeeb.twofa.account.OtherAccount
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.VaultBox
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.AuthHttpResponse
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpPassOutcome
import uniffi.beebeeb_uniffi.OtpPassRun
import uniffi.beebeeb_uniffi.OtpPassStep

/**
 * Decides when to read the codes the person keeps in Beebeeb Pass; what is read and kept is core's. It has nothing to do with sync, and runs
 * for who is signed in while the switch "Codes from Pass" is on: when the app comes to the front, after signing in, every 5 minutes in front,
 * and when the person asks. Failing without internet is silent: what was read before stays, and the next moment tries again. The codes go from
 * this phone as soon as that person is not signed in any more, or the switch goes off.
 */
class PassRunner(
    private val context: Context,
    private val scope: CoroutineScope,
    private val vault: VaultBox,
    private val settings: PhoneSettings,
    private val gate: () -> AccountGate,
) {
    private val oneAtATime = Mutex()

    private val running = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = running.asStateFlow()

    private val ended = MutableStateFlow<OtpPassOutcome?>(null)
    /** How the last run ended. In memory only. Null before the first one, and after the codes were forgotten. */
    val outcome: StateFlow<OtpPassOutcome?> = ended.asStateFlow()

    /** The run that is going on, for who has to end it. */
    @Volatile
    private var current: Job? = null

    /** When the last good run ended, on the clock that nobody can set. */
    @Volatile
    private var goodAt: Long? = null

    /** Whether the last run that ended got [OtpPassOutcome.UpToDate]. */
    @Volatile
    private var lastWasGood = false

    /** Call once, when the app has made its parts. */
    fun start() {
        val gate = gate()
        scope.launch {
            combine(gate.who, vault.state, settings.values, ::isLeftOver).distinctUntilChanged().collectLatest { left ->
                // Once is enough, unless the phone has no room to write it down. The list shows none of them in the meantime.
                while (left) {
                    forget()
                    delay(EVERY)
                }
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    combine(gate.who, vault.state, settings.values, ::readerIn)
                        .distinctUntilChanged()
                        .collectLatest { reader ->
                            // Without a reader a run that the person asked for ends too.
                            if (reader != null) whileInFront() else current?.cancel()
                        }
                } finally {
                    // Also one that the person asked for: nothing is read behind their back.
                    current?.cancel()
                }
            }
        }
    }

    private suspend fun whileInFront() = withContext(Dispatchers.Default) {
        launch { networkBack(context) { launch { run(unlessGood = true) } } }
        while (true) {
            val good = goodAt
            if (good == null || SystemClock.elapsedRealtime() - good >= NOT_AGAIN.inWholeMilliseconds) run()
            delay(EVERY)
        }
    }

    /**
     * One time reading, or null when there was none or it was ended. Asked while one is running, it waits and runs once more. [unlessGood]: not
     * when the run before it was good, also when that one only ended while this one waited.
     */
    suspend fun run(unlessGood: Boolean = false): OtpPassOutcome? = oneAtATime.withLock {
        if (unlessGood && lastWasGood) return@withLock null
        if (readerIn(gate().who.value, vault.state.value, settings.values.value) == null) return@withLock null
        running.value = true
        try {
            coroutineScope {
                val work = async { runOnce() }
                current = work
                val outcome = try {
                    work.await()
                } catch (_: CancellationException) {
                    // Only the run was ended, or everything around it too.
                    currentCoroutineContext().ensureActive()
                    null
                }
                if (outcome != null) {
                    ended.value = outcome
                    lastWasGood = outcome is OtpPassOutcome.UpToDate
                    // Not again this soon only counts after a good reading.
                    goodAt = if (lastWasGood) SystemClock.elapsedRealtime() else null
                }
                outcome
            }
        } finally {
            current = null
            running.value = false
        }
    }

    /** Only while [oneAtATime] is held. */
    private suspend fun runOnce(): OtpPassOutcome? {
        var made: OtpPassRun? = null
        try {
            val session = gate().session() ?: return null
            // Also when the app goes away at this moment: nobody else closes the run or the key.
            withContext(NonCancellable) {
                made = session.use { vault.slow { open -> open.passRun(it.userId, it.masterKey) } }
            }
            val run = made ?: return null
            var answer: AuthHttpResponse? = null
            while (true) {
                val sent = answer
                answer = null
                when (val step = withContext(Dispatchers.IO) { run.next(sent) }) {
                    is OtpPassStep.Send -> answer = gate().send(step.request, session.userId)
                    is OtpPassStep.Done -> {
                        if (step.outcome is OtpPassOutcome.SignedOut) gate().refused(sent)
                        return step.outcome
                    }
                }
            }
        } catch (_: CannotReach) {
            // Our own answer. Core never gives this one: an app drops the run instead.
            return OtpPassOutcome.Trouble("offline")
        } catch (_: OtherAccount) {
            // Somebody else signed in, or nobody is.
            return null
        } catch (_: OtpException) {
            // Ours too: the vault on this phone refused.
            return OtpPassOutcome.Trouble("vault")
        } catch (_: VaultClosed) {
            return null
        } finally {
            withContext(NonCancellable) {
                made?.let { withContext(Dispatchers.IO) { it.close() } }
                // Not a change by the person, so no sync comes after it.
                vault.reload()
            }
        }
    }

    /** Takes the codes from Pass out of the vault of this phone. They are still in Pass. */
    private suspend fun forget() {
        current?.cancel()
        oneAtATime.withLock {
            // The same person can be back by now.
            if (!isLeftOver(gate().who.value, vault.state.value, settings.values.value)) return@withLock
            try {
                // In one piece: the switch can go on again at this very moment, and then the list has to know, and it is read again at once.
                withContext(NonCancellable) {
                    goodAt = null
                    lastWasGood = false
                    vault.read { it.forgetPass() }
                    ended.value = null
                    vault.reload()
                }
            } catch (_: OtpException) {
                // Not written down. They stay out of sight, and [start] tries again.
            } catch (_: VaultClosed) {
                // The same, once the vault is open.
            }
        }
    }

    /** Whose codes may be read now. Null while there is nobody, the switch is off, or the vault is closed or still has those of somebody else. */
    private fun readerIn(who: Who, state: VaultState, phone: PhoneValues?): String? {
        val person = who as? Who.SignedIn ?: return null
        val snapshot = (state as? VaultState.Open)?.view?.snapshot ?: return null
        val isFree = snapshot.passUserId == null || snapshot.passUserId == person.userId
        return person.userId.takeIf { phone?.fromPass == true && isFree }
    }

    /** There are codes from Pass in the vault that may not be there. False while it is not known yet who is signed in. */
    private fun isLeftOver(who: Who, state: VaultState, phone: PhoneValues?): Boolean {
        val snapshot = (state as? VaultState.Open)?.view?.snapshot ?: return false
        if (who == Who.Loading || phone == null) return false
        return (snapshot.passUserId != null || snapshot.fromPass.isNotEmpty()) && readerIn(who, state, phone) == null
    }

    private companion object {
        val EVERY = 5.minutes
        /** By itself it does not read again this soon after a good run. */
        val NOT_AGAIN = 1.minutes
    }
}
