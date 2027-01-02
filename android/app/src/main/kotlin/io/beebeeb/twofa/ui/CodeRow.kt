package io.beebeeb.twofa.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.CounterShown
import io.beebeeb.twofa.R
import io.beebeeb.twofa.RowMark
import io.beebeeb.twofa.vault.LAST_SECONDS
import io.beebeeb.twofa.vault.LiveCode
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpKind

/** What a row shows where the code stands. */
@Immutable
sealed interface CodeFace {
    /** The code runs. [code] null: core has not answered yet; the row keeps its place. */
    @Immutable data class Timed(val code: State<LiveCode?>) : CodeFace
    /** Hidden until it is tapped. [code] is only there for the time that is left. */
    @Immutable data class Hidden(val code: State<LiveCode?>) : CodeFace
    /** A counter code before the tap: "Tap for a new code". */
    data object Counter : CodeFace
    /** A counter code after the tap. */
    @Immutable data class CounterMade(val shown: CounterShown) : CodeFace
}

/** One code with everything around it from the model: the same row in the list, a group and the search. */
@Composable
fun CodeRow(
    item: OtpItem,
    code: State<LiveCode?>,
    mark: RowMark,
    now: LongState,
    hide: Boolean,
    showNext: Boolean,
    /** With the counter code that stands on the row, if there is one. */
    onTap: (CounterShown?) -> Unit,
    onNewCounterCode: () -> Unit,
    modifier: Modifier = Modifier,
    onMore: (() -> Unit)? = null,
    onHold: (() -> Unit)? = null,
) {
    // Derived, so that a row is not drawn again every second when nothing in it changes.
    val timed = item.options.kind is OtpKind.Totp
    val open by remember(item.id, mark, hide) {
        derivedStateOf {
            if (timed) !hide || now.longValue < mark.shownUntil
            else mark.counter?.standsAt(now.longValue, hide) == true
        }
    }
    val face = when {
        timed && open -> CodeFace.Timed(code)
        timed -> CodeFace.Hidden(code)
        else -> mark.counter?.takeIf { open }?.let(CodeFace::CounterMade) ?: CodeFace.Counter
    }
    CodeRow(
        item = item,
        face = face,
        mark = mark,
        now = now,
        modifier = modifier,
        showNext = showNext,
        onTap = { onTap((face as? CodeFace.CounterMade)?.shown) },
        onNewCounterCode = onNewCounterCode,
        onMore = onMore,
        onHold = onHold,
    )
}

/**
 * The row itself, 108 high in every state, so that nothing moves when "Next" appears; higher when the text of the phone is larger, and then
 * with everything under each other. A thin line above it, or the space after a heading, is the list's.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CodeRow(
    item: OtpItem,
    face: CodeFace,
    mark: RowMark,
    now: LongState,
    onTap: () -> Unit,
    onNewCounterCode: () -> Unit,
    modifier: Modifier = Modifier,
    showNext: Boolean = true,
    onMore: (() -> Unit)? = null,
    onHold: (() -> Unit)? = null,
) {
    val touch = LocalHapticFeedback.current
    val large = LocalDensity.current.fontScale >= LARGE_TEXT
    val copied = mark.copied
    val fresh = mark.added
    val digits by remember(face) {
        derivedStateOf {
            when (face) {
                is CodeFace.Timed -> face.code.value?.digitsAt(now.longValue)
                is CodeFace.CounterMade -> face.shown.digits
                else -> null
            }
        }
    }
    val hasCode by remember(face) {
        derivedStateOf {
            when (face) {
                is CodeFace.Timed -> face.code.value != null
                is CodeFace.Hidden -> face.code.value != null
                else -> false
            }
        }
    }
    val spokenCode = digits?.let { stringResource(R.string.common_code_spoken, spelled(it)) }
        ?: stringResource(if (face == CodeFace.Counter) R.string.common_tap_for_code else R.string.common_code_hidden)
    val spoken = listOf(item.service, item.account, spokenCode).filter { it.isNotBlank() }.joinToString(", ")
    val ground by animateColorAsState(if (copied || fresh) Ak.colors.sel else Color.Transparent, label = "row")

    val press = Modifier
        .combinedClickable(
            role = Role.Button,
            onLongClick = onHold?.let { hold -> { touch.performHapticFeedback(HapticFeedbackType.LongPress); hold() } },
            onClick = { touch.performHapticFeedback(HapticFeedbackType.Confirm); onTap() },
        )
        // The time changes every second and stands beside this, not in it.
        .clearAndSetSemantics { contentDescription = spoken }

    val end: @Composable () -> Unit = {
        RowEnd(face, now, copied = copied, large = large, onNewCounterCode = onNewCounterCode)
    }
    val more: @Composable () -> Unit = {
        if (onMore != null) RowButton(AkIcon.MoreH, stringResource(R.string.common_more_for, item.service), Ak.colors.glyph, 20, onMore)
    }

    Box(modifier.fillMaxWidth().background(ground)) {
        if (large) {
            Column(Modifier.fillMaxWidth().then(press).padding(AkSize.gutter)) {
                CodeTile(item, size = 56.dp)
                Names(item, Modifier.padding(top = 12.dp), wrap = true)
                Digits(face, now)
                // Always there, so that nothing under it moves when the next code appears.
                UnderLine(face, now, showNext)
                // Room for the time, which is a stop of its own for TalkBack and lies over this.
                Box(Modifier.heightIn(min = AkSize.touch))
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 4.dp)) { more() }
            Box(Modifier.align(Alignment.BottomStart).padding(start = AkSize.gutter, bottom = AkSize.gutter).heightIn(min = AkSize.touch), Alignment.CenterStart) { end() }
        } else {
            Row(Modifier.fillMaxWidth().then(press).heightIn(min = 108.dp).padding(start = AkSize.gutter, top = 12.dp), Arrangement.spacedBy(16.dp)) {
                CodeTile(item)
                Column(Modifier.weight(1f)) {
                    Names(item, Modifier.padding(end = 48.dp), wrap = false)
                    Row {
                        Box(Modifier.weight(1f)) { Digits(face, now) }
                        Box(Modifier.widthIn(min = 96.dp))
                    }
                    // Always there, so that nothing under it moves when the next code appears.
                    UnderLine(face, now, showNext)
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp)) { more() }
            // On the line of the digits, however large the text is and also without an account.
            val density = LocalDensity.current
            val digitsTop = 14.dp + with(density) { (if (item.account.isBlank()) 22.sp else 40.sp).toDp() }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    // The refresh icon can be tapped: it stays clear of the three dots.
                    .padding(top = if (hasCode) digitsTop else maxOf(digitsTop, 54.dp), end = if (hasCode) AkSize.gutter else 0.dp)
                    .height(maxOf(34.dp, with(density) { 34.sp.toDp() }))
                    .wrapContentHeight(unbounded = true),
                Alignment.Center,
            ) { end() }
        }
    }
}

@Composable
private fun Names(item: OtpItem, modifier: Modifier, wrap: Boolean) {
    val lines = if (wrap) Int.MAX_VALUE else 1
    Column(modifier) {
        Text(item.service, style = Ak.type.body.copy(lineHeight = 22.sp), color = Ak.colors.ink, maxLines = lines, overflow = TextOverflow.Ellipsis)
        if (item.account.isNotBlank()) {
            Text(item.account, style = Ak.type.sub.copy(lineHeight = 18.sp), color = Ak.colors.sub, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Digits(face: CodeFace, now: LongState) {
    val digits by remember(face) {
        derivedStateOf {
            when (face) {
                is CodeFace.Timed -> face.code.value?.digitsAt(now.longValue)
                is CodeFace.CounterMade -> face.shown.digits
                else -> null
            }
        }
    }
    val last by remember(face) {
        derivedStateOf { face is CodeFace.Timed && face.code.value?.secondsLeft(now.longValue)?.let { it <= LAST_SECONDS } == true }
    }
    val place = Modifier.padding(top = 2.dp).heightIn(min = 34.dp)
    if (face == CodeFace.Counter) {
        Box(place, Alignment.CenterStart) { Text(stringResource(R.string.common_tap_for_code), style = Ak.type.body, color = Ak.colors.ink2) }
        return
    }
    val hidden = face is CodeFace.Hidden
    BasicText(
        text = if (hidden) HIDDEN else digits.orEmpty(),
        modifier = place,
        style = digitStyle(30.sp, 34.sp).copy(
            color = if (hidden) Ak.colors.ink2 else if (last) Ak.colors.red else Ak.colors.ink,
            letterSpacing = if (hidden) 1.8.sp else 0.sp,
        ),
        maxLines = 1,
        softWrap = false,
        // On one line at every text size.
        autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 30.sp, stepSize = 1.sp),
    )
}

@Composable
private fun RowEnd(face: CodeFace, now: LongState, copied: Boolean, large: Boolean, onNewCounterCode: () -> Unit) {
    val live = when (face) {
        is CodeFace.Timed -> face.code.value
        is CodeFace.Hidden -> face.code.value
        else -> null
    }
    if (live != null) {
        TimeLeft(live, now, copied = copied, ring = if (large) 32.dp else 20.dp)
    } else if (face == CodeFace.Counter || face is CodeFace.CounterMade) {
        val touch = LocalHapticFeedback.current
        RowButton(AkIcon.Refresh, stringResource(R.string.common_new_code), Ak.colors.ink2, 22) {
            touch.performHapticFeedback(HapticFeedbackType.Confirm)
            onNewCounterCode()
        }
    }
}

/** The line under the digits: "Next …" in the last seconds, or how often a counter code was used. Always keeps its place. */
@Composable
private fun UnderLine(face: CodeFace, now: LongState, showNext: Boolean) {
    // Derived, so that this line is not composed again every second when nothing in it changes.
    val next by remember(face, now, showNext) {
        derivedStateOf {
            val live = if (face is CodeFace.Timed) face.code.value else null
            val at = now.longValue
            // Not in the blink in which the digits are the next code already.
            if (live != null && showNext && live.secondsLeft(at) <= LAST_SECONDS && live.digitsAt(at) == live.digits) live.next else null
        }
    }
    val text = if (face is CodeFace.CounterMade) {
        stringResource(R.string.common_used_code, face.shown.used.toLong())
    } else {
        next?.let { stringResource(R.string.common_next, it) }
    }
    Under(text ?: " ")
}

@Composable
private fun Under(text: String) = Text(text, style = digitStyle(13.sp, 16.sp, FontWeight.Normal), color = Ak.colors.sub, maxLines = 1)

@Composable
private fun RowButton(icon: AkIcon, label: String, tint: Color, size: Int, onClick: () -> Unit) {
    Box(Modifier.size(AkSize.touch).clickable(role = Role.Button, onClick = onClick), Alignment.Center) { AIcon(icon, size = size.dp, tint = tint, label = label) }
}

/** The thin line between two rows, from where the text starts; [full] from edge to edge, between the favorites and the rest. */
@Composable
fun RowLine(modifier: Modifier = Modifier, full: Boolean = false) {
    val start = if (full) 0.dp else if (LocalDensity.current.fontScale >= LARGE_TEXT) AkSize.gutter else AkSize.textEdge
    Box(modifier.fillMaxWidth().padding(start = start, end = if (full) 0.dp else AkSize.gutter).height(AkSize.line).background(Ak.colors.line))
}
