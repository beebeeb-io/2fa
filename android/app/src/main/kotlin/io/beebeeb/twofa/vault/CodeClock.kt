package io.beebeeb.twofa.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import uniffi.beebeeb_uniffi.OtpCode
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.otpSpaced

/** A code as it is drawn: core's answer, with the digits in groups. */
class LiveCode(val code: OtpCode) {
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

/** Every time-based code by the id of its item. Asks core again only when a code ended, the vault changed or somebody set the clock. */
@Composable
fun rememberCodes(vault: VaultBox, now: LongState): State<Map<String, LiveCode>> {
    val state by vault.state.collectAsStateWithLifecycle()
    val view = (state as? VaultState.Open)?.view
    val codes = remember { mutableStateOf(emptyMap<String, LiveCode>()) }
    LaunchedEffect(view, now) {
        if (view == null) {
            codes.value = emptyMap()
            return@LaunchedEffect
        }
        var fresh = true
        snapshotFlow { now.longValue }.collect { at ->
            if (!fresh && codes.value.values.all { at in it.code.validFromMs until it.code.validUntilMs }) return@collect
            try {
                codes.value = vault.read { open -> open.codesAt(System.currentTimeMillis()).associate { it.id to LiveCode(it) } }
                fresh = false
            } catch (_: OtpException) {
            } catch (_: VaultClosed) {
            }
        }
    }
    return codes
}
