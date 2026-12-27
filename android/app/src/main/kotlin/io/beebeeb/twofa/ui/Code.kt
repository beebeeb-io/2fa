package io.beebeeb.twofa.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.R
import io.beebeeb.twofa.vault.LAST_SECONDS
import io.beebeeb.twofa.vault.LiveCode
import uniffi.beebeeb_uniffi.OtpItem

/** Digits that all have the same width, so that nothing jumps when they change. */
@Composable
internal fun digitStyle(size: TextUnit, line: TextUnit, weight: FontWeight = FontWeight.Medium): TextStyle =
    Ak.type.body.copy(fontSize = size, lineHeight = line, fontWeight = weight, letterSpacing = 0.sp, fontFeatureSettings = "tnum")

/** For TalkBack: "4 8 2 9 1 6", which it reads digit by digit. */
fun spelled(digits: String): String = digits.filterNot { it.isWhitespace() }.toList().joinToString(" ")

/** The letter of a code in its colour: [tone] 1 to 8, chosen by core and the same on every phone. Decoration: the name stands beside it. */
@Composable
fun CodeTile(letter: String, tone: Int, modifier: Modifier = Modifier, size: Dp = AkSize.tile) {
    val colors = Ak.colors
    val which = (tone - 1).mod(colors.vault.size)
    val shape = RoundedCornerShape(if (size >= 56.dp) AkSize.cornerSheet else AkSize.corner)
    Box(
        modifier.size(size).background(colors.vaultTint[which], shape).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        // Measured in dp: a part of a picture does not grow with the text of the phone.
        val letters = with(LocalDensity.current) { (size * 0.4f).toSp() }
        Text(letter, style = Ak.type.head.copy(fontSize = letters, lineHeight = letters * 1.3f), color = colors.vault[which], maxLines = 1, softWrap = false)
    }
}

@Composable
fun CodeTile(item: OtpItem, modifier: Modifier = Modifier, size: Dp = AkSize.tile) = CodeTile(item.letter, item.tone.toInt(), modifier, size)

/** The time a code has left: ink, red in the last 5 seconds. [part] is 1 at the start of the period. Only the picture; the seconds say it. */
@Composable
fun TimeRing(part: () -> Float, last: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val color = if (last) Ak.colors.red else Ak.colors.ink
    val track = Ak.colors.track
    Canvas(modifier.size(size)) {
        val width = (if (size >= 40.dp) 4.dp else 2.5.dp).toPx()
        val line = Stroke(width, cap = StrokeCap.Round)
        val corner = Offset(width / 2, width / 2)
        val inside = Size(this.size.width - width, this.size.height - width)
        drawArc(track, startAngle = 0f, sweepAngle = 360f, useCenter = false, topLeft = corner, size = inside, style = line)
        drawArc(color, startAngle = -90f, sweepAngle = 360f * part(), useCenter = false, topLeft = corner, size = inside, style = line)
    }
}

/**
 * The seconds and the ring. For TalkBack this is a stop of its own, "12 seconds left", said when somebody goes there: the row itself never
 * says it again by itself. [copied]: "Copied" stands in the place of the seconds.
 */
@Composable
fun TimeLeft(code: LiveCode, now: LongState, modifier: Modifier = Modifier, copied: Boolean = false, large: Boolean = false, ring: Dp = if (large) 32.dp else 20.dp) {
    val seconds by remember(code) { derivedStateOf { code.secondsLeft(now.longValue) } }
    val last = seconds <= LAST_SECONDS
    val spoken = pluralStringResource(R.plurals.common_seconds_left, seconds, seconds)
    Row(
        // As text and not as a description: TalkBack says it on arrival, and a changed description again every second.
        modifier.clearAndSetSemantics { text = AnnotatedString(spoken) },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (copied) stringResource(R.string.common_copied_short) else seconds.toString(),
            style = if (large) digitStyle(16.sp, 20.sp) else digitStyle(14.sp, 20.sp),
            color = if (copied) Ak.colors.ink else if (last) Ak.colors.red else Ak.colors.sub,
            maxLines = 1,
        )
        TimeRing(part = { code.partLeft(now.longValue) }, last = last, size = ring)
    }
}

/**
 * The code at 56 with its ring, on a screen of its own. [showNext]: "Next 330 754" under it in the last 5 seconds. The digits get
 * smaller when the text of the phone is too large for one line; they are never broken in two.
 */
@Composable
fun BigCode(code: LiveCode, now: LongState, modifier: Modifier = Modifier, showNext: Boolean = false) {
    val digits by remember(code) { derivedStateOf { code.digitsAt(now.longValue) } }
    val last by remember(code) { derivedStateOf { code.secondsLeft(now.longValue) <= LAST_SECONDS } }
    // Under the digits when the text is large: beside them there is no room left.
    val below = LocalDensity.current.fontScale >= LARGE_TEXT
    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BigDigits(digits.orEmpty(), if (last) Ak.colors.red else Ak.colors.ink, Modifier.weight(1f))
            if (!below) TimeLeft(code, now, large = true)
        }
        if (below) TimeLeft(code, now, large = true)
        // The line keeps its place, so that nothing under it moves.
        val next = code.next.takeIf { showNext && last && digits == code.digits }
        if (showNext) {
            Text(
                next?.let { stringResource(R.string.common_next, it) }.orEmpty(),
                Modifier.heightIn(min = 20.dp).clearAndSetSemantics { },
                style = digitStyle(14.sp, 20.sp, FontWeight.Normal),
                color = Ak.colors.sub,
            )
        }
    }
}

/** Any code at 56, also one without a time: the counter code that was just made. */
@Composable
fun BigDigits(digits: String, color: Color, modifier: Modifier = Modifier) {
    val spoken = if (digits.isEmpty()) "" else stringResource(R.string.common_code_spoken, spelled(digits))
    BasicText(
        digits,
        modifier.heightIn(min = 64.dp).clearAndSetSemantics { contentDescription = spoken },
        style = digitStyle(56.sp, 64.sp).copy(color = color, letterSpacing = (-0.56).sp),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 56.sp, stepSize = 1.sp),
    )
}

/** From here on rows stand under each other instead of beside each other. */
internal const val LARGE_TEXT = 1.5f

/** In the place of a code that is hidden. */
internal const val HIDDEN = "••• •••"
