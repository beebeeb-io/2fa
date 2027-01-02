package io.beebeeb.twofa.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AFieldIcon
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASwitchRow
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Marks
import io.beebeeb.twofa.of
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.BigCode
import io.beebeeb.twofa.ui.BigDigits
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LARGE_TEXT
import io.beebeeb.twofa.ui.HIDDEN
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.TimeLeft
import io.beebeeb.twofa.ui.digitStyle
import io.beebeeb.twofa.ui.rememberProof
import io.beebeeb.twofa.vault.KeepCodes
import io.beebeeb.twofa.vault.LiveCode
import io.beebeeb.twofa.vault.LiveCodes
import io.beebeeb.twofa.vault.rememberNow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import uniffi.beebeeb_uniffi.OtpAlgorithm
import uniffi.beebeeb_uniffi.OtpEarlier
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpKind
import uniffi.beebeeb_uniffi.OtpOptions
import uniffi.beebeeb_uniffi.OtpTextField

/** One code with everything about it. */
@Composable
fun DetailsScreen(app: AppModel, nav: Nav, id: String) {
    val list by app.list.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    val proof = rememberProof(app)
    var picking by rememberSaveable { mutableStateOf(false) }
    val now = rememberNow()
    KeepCodes(app.vault, app.codes, now)

    val found = list?.find(id)
    // Keeps the screen as it was while it leaves after "Move to Trash". Not a state: nothing has to be drawn again for it.
    val kept = remember(id) { arrayOfNulls<OtpItem>(1) }
    if (found != null) kept[0] = found
    val item = found ?: kept[0]
    // The list can come a moment after the vault; only the vault itself says the code is gone.
    val openView = view
    val gone = openView != null && openView.snapshot.items.none { it.id == id }
    LaunchedEffect(gone) { if (gone) nav.back() }

    AScreen(
        bar = {
            ABar(onBack = nav::back, textAction = ATextAction(stringResource(R.string.common_edit), enabled = found != null) { nav.go(Route.EditCode(id)) })
        },
        snackbar = LocalMessages.current,
    ) {
        if (item == null) return@AScreen
        Head(item)
        CodePart(app, item, app.codes, app.marks.collectAsStateWithLifecycle(), now)
        if (item.earlier.isNotEmpty()) Changed(app, item)
        AGroup {
            item {
                ARow(
                    stringResource(R.string.detail_group),
                    value = list?.group(item.groupId)?.name ?: stringResource(R.string.detail_none),
                    onClick = { picking = true },
                )
            }
            item {
                val note = item.note.trim()
                // A long note has no room beside its title.
                val below = note.length > NOTE_BESIDE || '\n' in note
                ARow(
                    stringResource(R.string.detail_note),
                    sub = if (below) note else null,
                    wrap = true,
                    value = if (below || note.isEmpty()) null else note,
                    onClick = { nav.go(Route.EditCode(id)) },
                )
            }
            item { ASwitchRow(stringResource(R.string.detail_favorite), checked = item.favorite, onCheckedChange = { app.setFavorite(listOf(id), it) }) }
            item { ARow(stringResource(R.string.detail_kind), sub = kindWords(item.options), wrap = true) }
            item { ARow(stringResource(R.string.detail_added), value = day(item.createdAtMs)) }
        }
        AGroup {
            item {
                val question = stringResource(R.string.detail_show_key_proof)
                ARow(stringResource(R.string.detail_show_key), onClick = { proof.ask(question) { nav.go(Route.SetupKey(id)) } })
            }
            item { ARow(stringResource(R.string.detail_to_trash), danger = true, onClick = { app.moveToTrash(listOf(id)) }) }
        }
    }

    if (picking && found != null) {
        GroupPickerSheet(
            app = app,
            selected = found.groupId,
            onPick = {
                picking = false
                app.setGroup(listOf(id), it)
            },
            onDismiss = { picking = false },
            lead = found,
        )
    }
}

@Composable
private fun Head(item: OtpItem) {
    val place = Modifier.fillMaxWidth().padding(start = AkSize.gutter, top = 12.dp, end = AkSize.gutter, bottom = 20.dp)
    if (LocalDensity.current.fontScale >= LARGE_TEXT) {
        Column(place, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CodeTile(item, size = 64.dp)
            Names(item)
        }
    } else {
        Row(place, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            CodeTile(item, size = 64.dp)
            Names(item, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Names(item: OtpItem, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(item.service, Modifier.semantics { heading() }, style = Ak.type.sheet, color = Ak.colors.ink)
        if (item.account.isNotBlank()) Text(item.account, style = Ak.type.sub, color = Ak.colors.sub)
    }
}

/** The code, and the button that copies it. The code keeps its height in every state, so that nothing under it moves. */
@Composable
private fun CodePart(app: AppModel, item: OtpItem, codes: LiveCodes, marks: State<Marks>, now: LongState) {
    val phone by app.phone.collectAsStateWithLifecycle()
    val touch = LocalHapticFeedback.current

    val timed = item.options.kind is OtpKind.Totp
    // Until the choices of this phone are known the code stays hidden.
    val hide = phone?.hideCodes != false
    val showNext = phone?.showNext == true
    val mark = remember(item.id, marks) { derivedStateOf { marks.value.of(item.id) } }
    val open by remember(item.id, timed, hide) {
        derivedStateOf {
            val own = mark.value
            if (timed) !hide || now.longValue < own.shownUntil
            // What stands here is what the button copies. After its time the line says "Tap for a new code" again.
            else own.counter?.standsAt(now.longValue, hide) == true
        }
    }
    val code = remember(app, item.id) { codes.of(item.id) }
    val made by remember(item.id, timed, open) { derivedStateOf { if (timed || !open) null else mark.value.counter } }
    val current by rememberUpdatedState(item)
    val onScreen by rememberUpdatedState(made)
    val tap = remember(app, touch) {
        {
            touch.performHapticFeedback(HapticFeedbackType.Confirm)
            app.tap(current, onScreen)
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = AkSize.gutter)) {
        if (timed) {
            TimedCode(code, open, showNext, now, tap)
        } else {
            val shown = made
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (shown != null) {
                    BigDigits(shown.digits, Ak.colors.ink, Modifier.weight(1f).pointerInput(tap) { detectTapGestures { tap() } })
                } else {
                    Box(Modifier.weight(1f).heightIn(min = 64.dp).clickable(role = Role.Button, onClick = tap), Alignment.CenterStart) {
                        Text(stringResource(R.string.common_tap_for_code), style = Ak.type.title.copy(fontWeight = FontWeight.Normal), color = Ak.colors.ink2)
                    }
                }
                AFieldIcon(
                    AkIcon.Refresh,
                    stringResource(R.string.common_new_code),
                    onClick = {
                        touch.performHapticFeedback(HapticFeedbackType.Confirm)
                        app.newCounterCode(item)
                    },
                    modifier = Modifier.offset(x = 14.dp),
                )
            }
            Text(
                made?.let { stringResource(R.string.common_used_code, it.used.toLong()) }.orEmpty(),
                Modifier.heightIn(min = 20.dp),
                style = digitStyle(14.sp, 20.sp, FontWeight.Normal),
                color = Ak.colors.sub,
            )
            Spacer(Modifier.height(8.dp))
        }
        ABtn(stringResource(R.string.detail_copy_code), onClick = tap, icon = AkIcon.Copy, enabled = timed || made != null, full = true)
    }
}

/** The digits, the seconds and the ring of a time-based code: only this part reads the code and the clock. */
@Composable
private fun TimedCode(code: State<LiveCode?>, open: Boolean, showNext: Boolean, now: LongState, tap: () -> Unit) {
    val live = code.value
    when {
        live == null -> Spacer(Modifier.height(64.dp))
        // TalkBack has the button for this.
        open -> BigCode(live, now, Modifier.pointerInput(tap) { detectTapGestures { tap() } }, showNext = showNext)
        else -> {
            val below = LocalDensity.current.fontScale >= LARGE_TEXT
            val hidden = stringResource(R.string.common_code_hidden)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clickable(role = Role.Button, onClick = tap).clearAndSetSemantics { contentDescription = hidden }) {
                    BigDigits(HIDDEN, Ak.colors.ink2)
                }
                if (!below) TimeLeft(live, now, large = true)
            }
            if (below) TimeLeft(live, now, large = true)
        }
    }
    // The place of the line with the next code, where that line is not drawn.
    if (showNext && (live == null || !open)) Spacer(Modifier.height(20.dp))
    Spacer(Modifier.height(if (showNext) 8.dp else 28.dp))
}

/** What another phone wrote at the same moment, line by line. */
@Composable
private fun Changed(app: AppModel, item: OtpItem) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = AkSize.gutter, top = 24.dp, end = AkSize.gutter, bottom = 8.dp)
            .background(Ak.colors.tile, RoundedCornerShape(AkSize.cornerBlock))
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AIcon(AkIcon.Devices, size = 20.dp, tint = Ak.colors.ink2)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.detail_changed), style = Ak.type.sub.copy(fontWeight = FontWeight.SemiBold), color = Ak.colors.ink)
            item.earlier.forEach { earlier ->
                EarlierLine(earlier) {
                    app.change { vault ->
                        try {
                            vault.useEarlier(item.id, earlier)
                        } catch (_: OtpException.NotFound) {
                            // Answered already, by a second tap or on another phone.
                        }
                    }
                }
            }
            ABtn(
                stringResource(R.string.detail_keep_current),
                onClick = { app.change { it.clearEarlier(item.id) } },
                // The words of the button line up with the text above it.
                modifier = Modifier.padding(top = 8.dp).offset(x = (-12).dp),
                kind = ABtnKind.Text,
                size = ABtnSize.Medium,
            )
        }
    }
}

@Composable
private fun EarlierLine(earlier: OtpEarlier, onUse: () -> Unit) {
    val words = if (earlier.text.isBlank()) stringResource(wasEmpty(earlier.field)) else stringResource(was(earlier.field), earlier.text)
    val text: @Composable (Modifier) -> Unit = { Text(words, it, style = Ak.type.sub, color = Ak.colors.ink2) }
    val use: @Composable () -> Unit = {
        ABtn(stringResource(R.string.detail_use_this), onClick = onUse, kind = ABtnKind.Outline, size = ABtnSize.Medium)
    }
    if (LocalDensity.current.fontScale >= LARGE_TEXT) {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            text(Modifier)
            use()
        }
    } else {
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            text(Modifier.weight(1f))
            use()
        }
    }
}

@StringRes
private fun was(field: OtpTextField): Int = when (field) {
    OtpTextField.SERVICE -> R.string.detail_service_was
    OtpTextField.ACCOUNT -> R.string.detail_account_was
    OtpTextField.NOTE -> R.string.detail_note_was
}

@StringRes
private fun wasEmpty(field: OtpTextField): Int = when (field) {
    OtpTextField.SERVICE -> R.string.detail_service_was_empty
    OtpTextField.ACCOUNT -> R.string.detail_account_was_empty
    OtpTextField.NOTE -> R.string.detail_note_was_empty
}

/** "Time-based, 30 seconds, SHA-1, 6 digits". */
@Composable
private fun kindWords(options: OtpOptions): String {
    val algorithm = when (options.algorithm) {
        OtpAlgorithm.SHA1 -> "SHA-1"
        OtpAlgorithm.SHA256 -> "SHA-256"
        OtpAlgorithm.SHA512 -> "SHA-512"
    }
    val digits = options.digits.toInt()
    return when (val kind = options.kind) {
        is OtpKind.Totp -> kind.periodSecs.toInt().let { pluralStringResource(R.plurals.detail_kind_time, it, it, algorithm, digits) }
        is OtpKind.Hotp -> stringResource(R.string.detail_kind_counter, algorithm, digits)
    }
}

/** "12 Oct 2026". */
@Composable
private fun day(ms: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(ms, locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())) }
}


/** The longest note that stands beside its title. */
private const val NOTE_BESIDE = 24
