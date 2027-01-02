package io.beebeeb.twofa.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import uniffi.beebeeb_uniffi.OtpCode
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.otpSpaced

/** A code as it is drawn: core's answer, with the digits in groups. */
@Immutable data class LiveCode(val code: OtpCode) {
    val digits: String = otpSpaced(code.code)
    val next: String? = code.next?.let(::otpSpaced)
    private val period: Long get() = code.validUntilMs - code.validFromMs

    /**
     * The digits at [now]. In the blink between the end of a period and the answer of core this is the next code, so a row never flickers.
     * Null when neither holds: the app was away, and an old code is never shown.
     */
    fun digitsAt(now: Long): String? = when (now) {
        in code.validFromMs until code.validUntilMs -> digits
        in code.validUntilMs until code.validUntilMs + period -> next
        else -> null
    }

    /** Whole seconds until the digits of [now] end, at least 1. */
    fun secondsLeft(now: Long): Int = ((millisLeft(now) + 999) / 1000).toInt().coerceAtLeast(1)

    /** 1 at the start of a period, 0 at its end. */
    fun partLeft(now: Long): Float = if (period <= 0) 0f else (millisLeft(now).toFloat() / period).coerceIn(0f, 1f)

    private fun millisLeft(now: Long): Long = if (period <= 0) 0 else period - (now - code.validFromMs).mod(period)
}

/** The codes of the whole app by the id of their item, each its own state so that a row is redrawn only when its own code changes. */
@Stable
class LiveCodes {
    private val states = mutableMapOf<String, MutableState<LiveCode?>>()

    /** The state of one item: always the same for the same id, null until its code is put. */
    fun of(id: String): State<LiveCode?> = states.getOrPut(id) { mutableStateOf(null) }

    fun now(id: String): LiveCode? = states[id]?.value

    /** Sets only what differs. An id that is not in [all] gets null. */
    fun put(all: Collection<LiveCode>) {
        val byId = all.associateBy { it.code.id }
        for ((id, live) in byId) {
            val state = states.getOrPut(id) { mutableStateOf(null) }
            if (state.value != live) state.value = live
        }
        for ((id, state) in states) {
            if (id !in byId && state.value != null) state.value = null
        }
    }

    fun clear() {
        for (state in states.values) if (state.value != null) state.value = null
    }

    /** A code has ended at [at], or only begins after it. */
    fun isOld(at: Long): Boolean = states.values.any { state ->
        val live = state.value
        live != null && at !in live.code.validFromMs until live.code.validUntilMs
    }
}

/** The last seconds of a code: red, with the next one under it. */
const val LAST_SECONDS = 5

/** The time, once a second, just after the whole second. Only runs while this is on the screen and the app is in front. */
@Composable
fun rememberNow(): LongState {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.longValue = System.currentTimeMillis()
                delay(1000 - now.longValue % 1000)
            }
        }
    }
    return now
}

/** Keeps the one set of codes of the app fresh: asks core when a code ended, the vault changed or somebody set the clock. */
@Composable
fun KeepCodes(vault: VaultBox, codes: LiveCodes, now: LongState) {
    LaunchedEffect(vault, codes) {
        snapshotFlow { now.longValue }.collect { at ->
            if (!codes.isOld(at)) return@collect
            val answer = try {
                vault.read { open -> open.codesAt(System.currentTimeMillis()).map(::LiveCode) }
            } catch (_: OtpException) {
                return@collect
            } catch (_: VaultClosed) {
                return@collect
            }
            // While core was busy a change of the vault can have put newer codes: what stands there is valid now, and this answer is dropped. Never
            // compare the times of the two: after somebody set the clock back the right answer is the one that begins earlier.
            if (!codes.isOld(System.currentTimeMillis())) return@collect
            codes.put(answer)
        }
    }
}
