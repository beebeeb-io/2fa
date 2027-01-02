package io.beebeeb.twofa.widget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LARGE_TEXT
import io.beebeeb.twofa.ui.TimeRing
import io.beebeeb.twofa.ui.digitStyle
import io.beebeeb.twofa.ui.spelled
import io.beebeeb.twofa.vault.LAST_SECONDS
import io.beebeeb.twofa.vault.LiveCode
import kotlinx.coroutines.delay
import uniffi.beebeeb_uniffi.OtpItem

@Composable
internal fun WidgetCodeScreen(
    activity: WidgetTapActivity,
    model: AppModel,
    codeId: String,
    item: OtpItem?,
    service: String,
    letter: String,
    tone: Int,
    opening: Boolean,
) {
    BackHandler { activity.close() }
    LaunchedEffect(Unit) { activity.armClose() }

    val large = LocalDensity.current.fontScale >= LARGE_TEXT
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250L)
            now = System.currentTimeMillis()
        }
    }

    var live by remember { mutableStateOf<LiveCode?>(null) }
    LaunchedEffect(codeId, item?.id) {
        if (item == null) return@LaunchedEffect
        while (true) {
            val t = System.currentTimeMillis()
            val cur = live
            if (cur == null || t >= cur.code.validUntilMs) {
                val fresh = runCatching { LiveCode(model.vault.read { it.codeAt(codeId, t) }) }.getOrNull()
                if (fresh != null) {
                    live = fresh
                    now = System.currentTimeMillis()
                }
            }
            delay(250L)
        }
    }

    val phone by model.phone.collectAsState()
    val code = live
    val digits = code?.digitsAt(now)
    val seconds = code?.secondsLeft(now) ?: 0
    val last = code != null && seconds <= LAST_SECONDS
    val showNext = phone?.showNext != false
    val next = if (last && showNext && code != null && digits == code.digits) code.next else null

    // 30 seconds from the moment the first code stood here, also when the code changes in between or was copied. Without a code: 30 seconds
    // after the window opened. A code never goes away again once it is here, so this starts again exactly once.
    val appeared = code != null
    LaunchedEffect(appeared) {
        delay(30_000L)
        activity.close()
    }

    var copiedFor by remember { mutableStateOf<String?>(null) }
    var copiedNext by remember { mutableStateOf(false) }
    var copiedNextUntil by remember { mutableStateOf(0L) }
    // The next code was copied while the old one still stands here: that is "Copied" too.
    val nextWaits = copiedFor != null && copiedNext && now < copiedNextUntil
    val copied = nextWaits || (copiedFor != null && digits != null && digits == copiedFor)
    var failed by remember { mutableStateOf(false) }

    val closeLabel = stringResource(R.string.widget_close)
    val loading = opening || code == null || digits == null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ak.colors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { activity.close() },
    ) {
        val cardInteraction = remember { MutableInteractionSource() }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = if (large) 12.dp else 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Ak.colors.sheet)
                .clickable(interactionSource = cardInteraction, indication = null) { }
                .verticalScroll(rememberScrollState())
                .padding(
                    start = if (large) 16.dp else 24.dp,
                    end = if (large) 16.dp else 24.dp,
                    top = 12.dp,
                    bottom = 20.dp,
                ),
        ) {
            if (large) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    TileBox(item, service, letter, tone, 56)
                    CloseButton(closeLabel) { activity.close() }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = service,
                    color = Ak.colors.ink,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (!item?.account.isNullOrBlank()) {
                    Text(
                        text = item?.account.orEmpty(),
                        color = Ak.colors.sub,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TileBox(item, service, letter, tone, 40)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = service,
                            color = Ak.colors.ink,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (!item?.account.isNullOrBlank()) {
                            Text(
                                text = item?.account.orEmpty(),
                                color = Ak.colors.sub,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                    CloseButton(closeLabel) { activity.close() }
                }
            }

            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (large) 72.dp else 64.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        color = Ak.colors.sub,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(if (large) 56.dp else 48.dp),
                    )
                } else if (digits != null) {
                    Digits(digits, if (last) Ak.colors.red else Ak.colors.ink)
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (large) 40.dp else 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!loading && code != null) {
                    TimeRing(
                        part = { code.partLeft(now) },
                        last = last,
                        size = if (large) 32.dp else 24.dp,
                    )
                    Text(
                        text = pluralStringResource(R.plurals.common_seconds_left, seconds, seconds),
                        color = if (last) Ak.colors.red else Ak.colors.sub,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                    )
                    if (next != null && !large) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = stringResource(R.string.common_next, next),
                            color = Ak.colors.sub,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                        )
                    }
                }
            }

            // Large text: beside the seconds there is no room left.
            if (large && next != null) {
                Text(text = stringResource(R.string.common_next, next), color = Ak.colors.sub, fontSize = 16.sp, lineHeight = 24.sp)
            }

            Spacer(Modifier.height(if (large) 12.dp else 8.dp))

            val canCopy = !loading && digits != null && item != null
            ABtn(
                label = stringResource(if (copied) R.string.common_copied_short else R.string.widget_copy),
                onClick = copy@{
                    val current = item ?: return@copy
                    val atTap = System.currentTimeMillis()
                    val cur = live ?: return@copy
                    val curDigits = cur.digitsAt(atTap) ?: return@copy
                    val takesNext = phone?.copyNext == true && cur.next != null && cur.secondsLeft(atTap) <= LAST_SECONDS
                    model.tap(current) { ok ->
                        failed = !ok
                        copiedNext = ok && takesNext
                        copiedFor = if (!ok) null else if (takesNext) cur.next else curDigits
                        copiedNextUntil = if (ok && takesNext) cur.code.validUntilMs else 0L
                    }
                },
                kind = if (copied) ABtnKind.Tonal else ABtnKind.Main,
                icon = if (copied) AkIcon.Check else AkIcon.Copy,
                enabled = canCopy,
                full = true,
            )

            Spacer(Modifier.height(12.dp))
            val said = when {
                failed -> stringResource(R.string.common_failed)
                nextWaits ->
                    pluralStringResource(R.plurals.common_copied_next, seconds.coerceAtLeast(1), seconds.coerceAtLeast(1))
                copied -> stringResource(R.string.widget_said_copied)
                else -> stringResource(R.string.widget_said_closes)
            }
            Text(
                text = said,
                color = Ak.colors.sub,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TileBox(item: OtpItem?, service: String, letter: String, tone: Int, size: Int) {
    val mod = Modifier.size(size.dp)
    if (item != null) {
        CodeTile(item = item, modifier = mod, size = size.dp)
    } else {
        CodeTile(letter = letter.ifEmpty { service.take(1) }, tone = tone, modifier = mod, size = size.dp)
    }
}

@Composable
private fun CloseButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AIcon(icon = AkIcon.Close, size = 24.dp, tint = Ak.colors.sub, label = label)
    }
}

@Composable
private fun Digits(digits: String, color: Color) {
    val spoken = stringResource(R.string.common_code_spoken, spelled(digits))
    val size = if (digits.length > 7) 48.sp else 56.sp
    val line = if (digits.length > 7) 56.sp else 64.sp
    BasicText(
        text = digits,
        style = digitStyle(size = size, line = line).copy(color = color, letterSpacing = (-0.56).sp),
        modifier = Modifier
            .widthIn(max = 320.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = size, stepSize = 1.sp),
    )
}
