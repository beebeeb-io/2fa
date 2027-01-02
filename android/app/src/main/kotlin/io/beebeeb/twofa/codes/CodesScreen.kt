package io.beebeeb.twofa.codes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABarAction
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.ADialogRows
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.AMenuItem
import io.beebeeb.kit.ARadioRow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.CodesBanner
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.Order
import io.beebeeb.twofa.PhoneValues
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.add.AddSheet
import io.beebeeb.twofa.backup.SecondCopySheet
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.Tabs
import io.beebeeb.twofa.ui.rememberProof
import io.beebeeb.twofa.vault.CantOpen
import io.beebeeb.twofa.vault.KeepCodes
import io.beebeeb.twofa.vault.VaultState
import io.beebeeb.twofa.vault.rememberNow
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpSyncOutcome
import uniffi.beebeeb_uniffi.OtpSyncState

/** The tab Codes, with [CodeMenuSheet], the sheet to add and the sheet after the first code. */
@Composable
fun CodesScreen(app: AppModel, nav: Nav) {
    val state by app.vaultState.collectAsStateWithLifecycle()
    val known by app.list.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    val phoneNow by app.phone.collectAsStateWithLifecycle()
    val marks = app.marks.collectAsStateWithLifecycle()
    val banner by app.banner.collectAsStateWithLifecycle()
    val hasNote by app.gate.hasNote.collectAsStateWithLifecycle()
    val who by app.gate.who.collectAsStateWithLifecycle()
    val syncing by app.sync.busy.collectAsStateWithLifecycle()
    val readingPass by app.pass.busy.collectAsStateWithLifecycle()
    val secondCopy by app.secondCopy.collectAsStateWithLifecycle()
    val phone = phoneNow ?: PhoneValues()
    val list = known
    val proof = rememberProof(app)

    val now = rememberNow()
    KeepCodes(app.vault, app.codes, now)
    val added by remember(marks) { derivedStateOf { marks.value.added } }

    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = list?.groups.orEmpty()
    val group = list?.group(chosen)
    val favorites = remember(list, group) { list?.favorites.orEmpty().filter { group == null || it.groupId == group.id } }
    val rest = remember(list, group) { list?.rest.orEmpty().filter { group == null || it.groupId == group.id } }

    // They are in no group.
    val fromPass = if (group == null) list?.fromPass.orEmpty() else emptyList()

    var adding by rememberSaveable { mutableStateOf(false) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    var emptying by rememberSaveable { mutableStateOf(false) }
    var menuOf by rememberSaveable { mutableStateOf<String?>(null) }

    // While it is tried again the page keeps saying what it said, instead of going blank.
    var lastWhy by remember { mutableStateOf<CantOpen?>(null) }
    LaunchedEffect(state) {
        when (val it = state) {
            is VaultState.Closed -> lastWhy = it.why
            is VaultState.Open -> lastWhy = null
            VaultState.Opening -> Unit
        }
    }
    val closed = (state as? VaultState.Closed)?.why ?: lastWhy.takeIf { state == VaultState.Opening }

    val hasOwn = closed == null && list != null && list.all.isNotEmpty()
    val hasCodes = hasOwn || closed == null && list != null && list.fromPass.isNotEmpty()

    // What another app shared opens over the list. What comes of it is on the list, not behind a sheet.
    val shared = app.handed
    LaunchedEffect(shared) {
        if (shared != null) {
            adding = false
            menuOf = null
        }
    }

    // "Add a code" on a widget: the add sheet opens over the list, also when there are no codes yet. A vault that can't be opened drops it.
    LaunchedEffect(app.openAdd, closed, list) {
        if (!app.openAdd) return@LaunchedEffect
        when {
            closed != null -> app.openAdd = false
            list != null -> {
                app.openAdd = false
                adding = true
            }
        }
    }
    val asList = hasCodes && (favorites.isNotEmpty() || rest.isNotEmpty() || fromPass.isNotEmpty())
    val rows = rememberLazyListState()
    val page = rememberScrollState()
    val under by remember { derivedStateOf { rows.canScrollBackward } }

    // A code that was just saved is brought into sight.
    LaunchedEffect(added, list, group) {
        val id = added ?: return@LaunchedEffect
        val item = list?.find(id) ?: return@LaunchedEffect
        // A link can have opened over a sheet. The new code is on the list, not behind that.
        adding = false
        menuOf = null
        if (group != null && item.groupId != group.id) {
            chosen = null
            return@LaunchedEffect
        }
        val seen = rows.layoutInfo
        // Not what lies behind the floating bar.
        val end = seen.viewportEndOffset - seen.afterContentPadding
        if (seen.visibleItemsInfo.any { it.key == id && it.offset >= seen.viewportStartOffset && it.offset + it.size <= end }) return@LaunchedEffect
        // The top of the page is a row of its own, and so is the heading above the favorites.
        val inFavorites = favorites.indexOfFirst { it.id == id }
        val at = when {
            inFavorites >= 0 -> 2 + inFavorites
            favorites.isEmpty() -> 1 + rest.indexOfFirst { it.id == id }
            else -> 2 + favorites.size + rest.indexOfFirst { it.id == id }
        }
        rows.scrollToItem(at)
    }

    val menu = listOf(
        AMenuItem(stringResource(R.string.common_edit), AkIcon.Edit, enabled = hasOwn) { nav.go(Route.Arrange()) },
        AMenuItem(
            stringResource(R.string.codes_order),
            AkIcon.Sort,
            sub = stringResource(if (phone.order == Order.Own) R.string.codes_order_own else R.string.codes_order_name),
        ) { ordering = true },
        AMenuItem(stringResource(R.string.codes_groups), AkIcon.Folder) { nav.go(Route.Groups) },
        AMenuItem(stringResource(R.string.codes_hide), AkIcon.EyeOff, checked = phone.hideCodes) {
            app.choose { setHideCodes(!phone.hideCodes) }
        },
    )
    val search = stringResource(R.string.codes_search)

    PullToSync(app) {
        // One frame for everything the tab can show: a message with Undo stays when the list under it becomes empty.
        AScreen(
            bar = {
                ABar(
                    title = stringResource(R.string.common_tab_codes),
                    root = true,
                    scrolled = asList && under,
                    actions = if (hasCodes) listOf(ABarAction(AkIcon.Search, search) { nav.go(Route.Search) }) else emptyList(),
                    menu = if (hasCodes) menu else null,
                )
            },
            nav = { Tabs(nav, Route.Codes, onAdd = if (hasCodes) ({ adding = true }) else null) },
            snackbar = LocalMessages.current,
            scroll = if (asList) null else page,
        ) {
            val top: @Composable () -> Unit = {
                Column {
                    if (hasCodes && groups.isNotEmpty()) GroupChips(groups, group?.id) { chosen = it }
                    app.gate.Banner { nav.go(Route.Account(it.name)) }
                    banner?.let { BannerAbove(app, nav, it, proof) }
                }
            }
            when {
                closed != null -> CodesClosed(
                    why = closed,
                    busy = state == VaultState.Opening,
                    onRestore = {
                        app.drafts.clear()
                        nav.go(Route.Restore)
                    },
                    onSignIn = { if (who is Who.SignedIn) startWithAccount(app) else nav.go(Route.SignIn(forCodes = true)) },
                    onStartEmpty = { emptying = true },
                    onTryAgain = app::tryOpenAgain,
                )
                list == null -> Unit
                !hasCodes -> {
                    top()
                    NoCodes(
                        app,
                        nav,
                        getting = who is Who.SignedIn &&
                            (syncing && view?.sync?.isFirst == true || readingPass && view != null && view?.snapshot?.passUserId == null),
                        // The banner about paused sync has that button already.
                        canSignIn = who is Who.SignedOut && banner != CodesBanner.SignedOut,
                    )
                }
                asList -> LazyColumn(Modifier.fillMaxSize(), state = rows, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                    item(key = "top") {
                        Column {
                            top()
                            if (phone.hideCodes) HiddenHint()
                        }
                    }
                    if (favorites.isNotEmpty()) {
                        item(key = "favorites", contentType = LIST_HEADING) { AHeading(stringResource(R.string.codes_favorites), first = banner == null && !hasNote && !phone.hideCodes) }
                    }
                    itemsIndexed(favorites, key = { _, item -> item.id }, contentType = { _, _ -> LIST_CODE }) { i, item ->
                        CodeItem(
                            app, item, marks, now, phone.hideCodes, phone.showNext,
                            line = i > 0,
                            onMore = { menuOf = item.id },
                            onHold = { nav.go(Route.Arrange(item.id)) },
                        )
                    }
                    itemsIndexed(rest, key = { _, item -> item.id }, contentType = { _, _ -> LIST_CODE }) { i, item ->
                        val afterFavorites = i == 0 && favorites.isNotEmpty()
                        CodeItem(
                            app, item, marks, now, phone.hideCodes, phone.showNext,
                            line = i > 0 || afterFavorites,
                            full = afterFavorites,
                            onMore = { menuOf = item.id },
                            onHold = { nav.go(Route.Arrange(item.id)) },
                        )
                    }
                    passSection(
                        app, fromPass, marks, now, phone.hideCodes, phone.showNext,
                        first = favorites.isEmpty() && rest.isEmpty() && banner == null && !hasNote && !phone.hideCodes,
                        explained = true,
                    )
                }
                else -> {
                    top()
                    // Without a group there is always a row, so there is one here.
                    if (group != null) NoCodesInGroup(group.name) { nav.go(Route.AddToGroup(group.id)) }
                }
            }
        }
    }

    // One sheet at a time.
    val item = menuOf?.let { list?.find(it) }
    when {
        item != null -> CodeMenuSheet(app, nav, item, onDismiss = { menuOf = null })
        adding -> AddSheet(app, nav, onDismiss = { adding = false })
        secondCopy -> SecondCopySheet(app, nav, onDismiss = app::secondCopyDone)
    }
    if (ordering) OrderDialog(app, phone.order, onDismiss = { ordering = false })
    if (emptying && closed != null) {
        ADialog(
            title = stringResource(R.string.codes_closed_empty_title),
            text = stringResource(R.string.codes_closed_empty_text),
            onDismiss = { emptying = false },
            actions = listOf(
                ADialogAction(stringResource(R.string.common_cancel)) { emptying = false },
                ADialogAction(stringResource(R.string.codes_closed_empty), danger = true) {
                    emptying = false
                    app.startEmpty()
                },
            ),
        )
    }
}

/** Nothing came from the account yet, and no sync said why not. The time alone is no sign: it is also empty when the codes there can't be opened. */
private val OtpSyncState.isFirst: Boolean get() = on && lastSyncedMs == null && (outcome == null || outcome is OtpSyncOutcome.Trouble)

/** "Sign in to sync" for somebody who is signed in already: the unreadable file moves aside and the account brings the codes. */
private fun startWithAccount(app: AppModel) {
    // Not in the scope of the screen: it changes as soon as the new vault is open, halfway through this.
    app.viewModelScope.launch {
        if (app.vault.startOver(keepOld = true)) {
            if (!app.sync.turnOn()) app.sayFailed()
            return@launch
        }
        // The old codes opened after all. They sync too, unless they belong to another account: then the page Sync asks.
        val sync = (app.vault.state.value as? VaultState.Open)?.view?.sync ?: return@launch app.sayFailed()
        val userId = (app.gate.who.value as? Who.SignedIn)?.userId
        if (!sync.on && (sync.userId == null || sync.userId == userId) && !app.sync.turnOn()) app.sayFailed()
    }
}

@Composable
private fun OrderDialog(app: AppModel, order: Order, onDismiss: () -> Unit) {
    val choose = { new: Order ->
        onDismiss()
        app.choose { setOrder(new) }
    }
    ADialog(
        title = stringResource(R.string.codes_order),
        onDismiss = onDismiss,
        actions = listOf(ADialogAction(stringResource(R.string.common_cancel), onClick = onDismiss)),
    ) {
        ADialogRows {
            ARadioRow(stringResource(R.string.codes_order_own), selected = order == Order.Own, onClick = { choose(Order.Own) })
            ARadioRow(stringResource(R.string.codes_order_name), selected = order == Order.Name, onClick = { choose(Order.Name) })
        }
    }
}
