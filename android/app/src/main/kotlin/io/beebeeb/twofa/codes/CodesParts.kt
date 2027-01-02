package io.beebeeb.twofa.codes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AChip
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ALead
import io.beebeeb.kit.AList
import io.beebeeb.kit.APullToRefresh
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.CodesBanner
import io.beebeeb.twofa.Marks
import io.beebeeb.twofa.of
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.settings.HelpTopic
import io.beebeeb.twofa.sync.isOffline
import io.beebeeb.twofa.ui.CodeRow
import io.beebeeb.twofa.ui.Proof
import io.beebeeb.twofa.ui.RowLine
import io.beebeeb.twofa.vault.CantOpen
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpGroup
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpPassOutcome
import uniffi.beebeeb_uniffi.OtpSyncOutcome

/**
 * One code in the list or in the search. [line]: the thin line above it; [full]: from edge to edge, where the favorites end. Without [onMore]
 * the row has no three dots, and without [onHold] a long press does nothing: a code from Pass can only be copied.
 */
@Composable
internal fun CodeItem(
    app: AppModel,
    item: OtpItem,
    marks: State<Marks>,
    now: LongState,
    hide: Boolean,
    showNext: Boolean,
    line: Boolean,
    onMore: (() -> Unit)?,
    onHold: (() -> Unit)?,
    full: Boolean = false,
) {
    val code = remember(app, item.id) { app.codes.of(item.id) }
    val mark by remember(item.id, marks) { derivedStateOf { marks.value.of(item.id) } }
    Box(Modifier.fillMaxWidth().padding(top = if (full) PART_GAP else 0.dp)) {
        CodeRow(
            item = item,
            code = code,
            mark = mark,
            now = now,
            hide = hide,
            showNext = showNext,
            onTap = { app.tap(item, onScreen = it) },
            onNewCounterCode = { app.newCounterCode(item) },
            onMore = onMore,
            onHold = onHold,
        )
        if (line) RowLine(Modifier.align(Alignment.TopCenter), full = full)
    }
}

/** All and the groups. On one line at every text size; it scrolls. */
@Composable
internal fun GroupChips(groups: List<OtpGroup>, chosen: String?, onChoose: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = AkSize.gutter, top = 12.dp, end = AkSize.gutter, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AChip(stringResource(R.string.codes_all), { onChoose(null) }, on = chosen == null)
        groups.forEach { group -> AChip(group.name, { onChoose(group.id) }, on = chosen == group.id) }
    }
}

/** What a tap does while the codes are hidden. */
@Composable
internal fun HiddenHint() {
    Row(
        Modifier.fillMaxWidth().padding(start = AkSize.gutter, top = 8.dp, end = AkSize.gutter, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AIcon(AkIcon.EyeOff, size = 18.dp, tint = Ak.colors.sub)
        Text(stringResource(R.string.codes_hint_hidden), Modifier.weight(1f), style = Ak.type.sub, color = Ak.colors.sub)
    }
}

/** What a person must know or solve, or the way back to a question that is still open. Which one is due is up to `AppModel.banner`. */
@Composable
internal fun BannerAbove(app: AppModel, nav: Nav, banner: CodesBanner, proof: Proof) {
    val makeBackup = stringResource(R.string.codes_make_backup)
    val backUp = { proof.ask(makeBackup) { nav.go(Route.MakeBackup) } }
    when (banner) {
        CodesBanner.NoBackup -> ABanner(
            title = null,
            text = stringResource(R.string.codes_banner_backup),
            icon = AkIcon.Phone,
            actionKind = ABtnKind.Outline,
            action = ATextAction(stringResource(R.string.codes_banner_backup_action), onClick = backUp),
            onClose = app::closeBackupBanner,
        )
        is CodesBanner.BackupBehind -> ABanner(
            title = null,
            text = pluralStringResource(R.plurals.codes_banner_behind, banner.codes, banner.codes),
            icon = AkIcon.Phone,
            actionKind = ABtnKind.Outline,
            action = ATextAction(stringResource(R.string.codes_banner_backup_action), onClick = backUp),
            onClose = app::closeBackupBanner,
        )
        is CodesBanner.OwnAccountCode -> ABanner(
            title = null,
            text = stringResource(R.string.codes_banner_own),
            tone = AkTone.Amber,
            icon = AkIcon.Warn,
            actionKind = ABtnKind.Outline,
            action = ATextAction(makeBackup, onClick = backUp),
        )
        CodesBanner.SignedOut -> ABanner(
            title = null,
            text = stringResource(R.string.codes_banner_signed_out),
            icon = AkIcon.Sync,
            actionKind = ABtnKind.Outline,
            action = ATextAction(stringResource(R.string.codes_banner_sign_in)) { nav.go(Route.SignIn()) },
        )
        CodesBanner.LimitReached -> ABanner(
            title = null,
            text = stringResource(R.string.codes_banner_limit),
            tone = AkTone.Amber,
            icon = AkIcon.Warn,
            actionKind = ABtnKind.Outline,
            action = ATextAction(stringResource(R.string.codes_banner_limit_action)) { nav.go(Route.Trash) },
        )
        CodesBanner.EmptiedElsewhere -> ABanner(
            title = null,
            text = stringResource(R.string.codes_banner_emptied),
            tone = AkTone.Amber,
            icon = AkIcon.Warn,
            actionKind = ABtnKind.Outline,
            action = ATextAction(stringResource(R.string.codes_banner_open)) { nav.go(Route.EmptiedElsewhere) },
        )
        CodesBanner.MasterKeyChanged -> ABanner(
            title = null,
            text = stringResource(R.string.codes_banner_key),
            tone = AkTone.Amber,
            icon = AkIcon.Warn,
            actionKind = ABtnKind.Outline,
            action = ATextAction(stringResource(R.string.codes_banner_open)) { nav.go(Route.MasterKeyChanged) },
        )
    }
}

/** An empty list. [getting]: the first sync after signing in is running. */
@Composable
internal fun ColumnScope.NoCodes(app: AppModel, nav: Nav, getting: Boolean, canSignIn: Boolean) {
    val go = { route: Route ->
        app.drafts.clear()
        nav.go(route)
    }
    // Two springs and not a weight on the text itself: on a low screen they give way and nothing is cut off.
    Spacer(Modifier.weight(1f))
    AEmpty(
        icon = AkIcon.Otp,
        title = stringResource(if (getting) R.string.codes_empty_getting else R.string.codes_empty_title),
        text = stringResource(R.string.codes_empty_text),
        action = { ABtn(stringResource(R.string.codes_add_scan), { go(Route.Scanner()) }, icon = AkIcon.Scan) },
        second = if (getting) null else ATextAction(stringResource(R.string.codes_empty_help)) { go(Route.HelpPage(HelpTopic.FirstCode.name)) },
    )
    Spacer(Modifier.weight(1f))
    AList {
        item {
            ARow(
                stringResource(R.string.codes_add_import),
                lead = ALead.Tile(AkIcon.Import),
                sub = stringResource(R.string.codes_add_import_sub),
                wrap = true,
                onClick = { go(Route.ImportFrom) },
            )
        }
        item {
            ARow(
                stringResource(R.string.codes_add_restore),
                lead = ALead.Tile(AkIcon.Restore),
                sub = stringResource(R.string.codes_add_restore_sub),
                wrap = true,
                onClick = { go(Route.Restore) },
            )
        }
        item {
            ARow(
                stringResource(R.string.codes_add_key),
                lead = ALead.Tile(AkIcon.Key),
                sub = stringResource(R.string.codes_empty_key_sub),
                wrap = true,
                onClick = { go(Route.EnterKey) },
            )
        }
    }
    if (canSignIn) {
        AActions { ABtn(stringResource(R.string.codes_empty_sign_in), { nav.go(Route.SignIn(forCodes = true)) }, kind = ABtnKind.Text, full = true) }
    }
}

/** A group without codes. */
@Composable
internal fun ColumnScope.NoCodesInGroup(name: String, onAdd: () -> Unit) {
    Spacer(Modifier.weight(1f))
    AEmpty(
        icon = AkIcon.Folder,
        title = stringResource(R.string.codes_group_empty, name),
        action = { ABtn(stringResource(R.string.codes_group_add), onAdd, kind = ABtnKind.Tonal, size = ABtnSize.Medium) },
    )
    Spacer(Modifier.weight(1f))
}

/** There may be codes, but they can't be shown. Never an empty list. [busy]: it is being tried again. */
@Composable
internal fun ColumnScope.CodesClosed(why: CantOpen, busy: Boolean, onRestore: () -> Unit, onSignIn: () -> Unit, onStartEmpty: () -> Unit, onTryAgain: () -> Unit) {
    val waysBack: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ABtn(stringResource(R.string.codes_add_restore), onRestore, size = ABtnSize.Medium, enabled = !busy)
            ABtn(stringResource(R.string.codes_closed_sign_in), onSignIn, kind = ABtnKind.Text, size = ABtnSize.Medium, enabled = !busy)
        }
    }
    val startEmpty = ATextAction(stringResource(R.string.codes_closed_empty), enabled = !busy, danger = true, onClick = onStartEmpty)
    Spacer(Modifier.weight(1f))
    when (why) {
        CantOpen.WrongKey -> AEmpty(
            icon = AkIcon.Lock,
            title = stringResource(R.string.codes_closed_key_title),
            text = stringResource(R.string.codes_closed_key_text),
            action = waysBack,
            second = startEmpty,
        )
        CantOpen.Damaged -> AEmpty(icon = AkIcon.Note, title = stringResource(R.string.codes_closed_damaged), action = waysBack, second = startEmpty)
        CantOpen.NewerVersion -> AEmpty(
            icon = AkIcon.Info,
            title = stringResource(R.string.codes_closed_newer_title),
            text = stringResource(R.string.codes_closed_newer_text),
        )
        CantOpen.Trouble -> AEmpty(
            icon = AkIcon.Lock,
            title = stringResource(R.string.codes_closed_trouble_title),
            text = stringResource(R.string.codes_closed_trouble_text),
            action = { ABtn(stringResource(R.string.common_try_again), onTryAgain, size = ABtnSize.Medium, busy = busy) },
        )
    }
    Spacer(Modifier.weight(1f))
}

/** Pulling the page down syncs, and reads the codes from Pass again. Only for who has one of the two on; else there is nothing to pull for. */
@Composable
internal fun PullToSync(app: AppModel, content: @Composable () -> Unit) {
    val view by app.view.collectAsStateWithLifecycle()
    val who by app.gate.who.collectAsStateWithLifecycle()
    val phone by app.phone.collectAsStateWithLifecycle()
    val on = who is Who.SignedIn && (view?.sync?.on == true || phone?.fromPass == true)
    val scope = rememberCoroutineScope()
    var pulled by remember { mutableStateOf(false) }
    APullToRefresh(
        refreshing = pulled,
        enabled = on,
        onRefresh = {
            scope.launch {
                pulled = true
                try {
                    // Side by side. What is off does nothing.
                    coroutineScope {
                        val sync = async { app.sync.run() }
                        val pass = async { app.pass.run() }
                        val syncEnd = sync.await()
                        val passEnd = pass.await()
                        val syncOff = syncEnd?.isOffline == true
                        val passOff = passEnd is OtpPassOutcome.Trouble && passEnd.code == "offline"
                        // An error of either kind brought nothing in.
                        val brought = (syncEnd != null && syncEnd !is OtpSyncOutcome.Trouble) || (passEnd != null && passEnd !is OtpPassOutcome.Trouble)
                        // Without internet and nothing came in, a pull says so once.
                        if ((syncOff || passOff) && !brought) app.say(R.string.settings_sync_later)
                    }
                    // Without internet the answer is there at once; the ring has to be seen to go away again.
                    delay(SEEN)
                } finally {
                    pulled = false
                }
            }
        },
        content = content,
    )
}

/** Between the favorites and the line above the rest. */
internal val PART_GAP = 12.dp

private const val SEEN = 400L
