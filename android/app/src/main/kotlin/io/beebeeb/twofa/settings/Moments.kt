package io.beebeeb.twofa.settings

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.beebeeb.twofa.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** The time, now and then: enough for "just now" to end. */
@Composable
fun rememberSlowNow(): LongState {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            now.longValue = System.currentTimeMillis()
        }
    }
    return now
}

/** "today, 14:20", "yesterday, 09:12", "3 December", in the way of the phone. [justNow]: the last minute is "just now". */
@Composable
fun moment(ms: Long, now: Long, justNow: Boolean): String {
    // What was written a second after this screen looked at the clock is not in the future.
    if (justNow && now - ms in -60_000L until 90_000L) return stringResource(R.string.settings_just_now)
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val time = DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_TIME)
    return when (day) {
        today -> stringResource(R.string.settings_today, time)
        today.minusDays(1) -> stringResource(R.string.settings_yesterday, time)
        // Android adds the year when it is another one.
        else -> DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE)
    }
}
