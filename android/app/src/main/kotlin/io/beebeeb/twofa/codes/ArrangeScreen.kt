package io.beebeeb.twofa.codes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.ABarAction
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ANav
import io.beebeeb.kit.ANavItem
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ARowLine
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASelBar
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.Order
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.detail.GroupPickerSheet
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.RowLine
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpItem

/** Selecting codes and putting them in order. [first] is selected already. */
@Composable
fun ArrangeScreen(app: AppModel, nav: Nav, first: String?) {
    val list by app.list.collectAsStateWithLifecycle()
    val phone by app.phone.collectAsStateWithLifecycle()
    val rows = rememberLazyListState()
    val reorder = remember(rows) { Reorder(rows) }
    var marked by rememberSaveable { mutableStateOf(listOfNotNull(first)) }
    var picking by rememberSaveable { mutableStateOf(false) }

    val now = list
    // A sync can take away what was selected.
    val chosen = now?.all.orEmpty().filter { it.id in marked }
    val ids = chosen.map { it.id }

    LaunchedEffect(now) {
        if (now != null) reorder.meet(now.favorites.map { it.id }, now.rest.map { it.id })
        reorder.forget()
        if (now != null && now.all.isEmpty()) nav.back()
    }
    // Once, for who came here by holding a row further down.
    var shown by rememberSaveable { mutableStateOf(first == null) }
    LaunchedEffect(now == null) {
        if (shown || now == null) return@LaunchedEffect
        shown = true
        val inFavorites = now.favorites.indexOfFirst { it.id == first }
        val inRest = now.rest.indexOfFirst { it.id == first }
        val headings = if (now.favorites.isEmpty()) 0 else 1
        val at = if (inFavorites >= 0) headings + inFavorites else headings + now.favorites.size + inRest
        // With a few rows above it, so that it is clear where it stands.
        if (inFavorites >= 0 || inRest >= 0) rows.scrollToItem((at - ROWS_ABOVE).coerceAtLeast(0))
    }
    val step = with(LocalDensity.current) { SCROLL_STEP.toPx() }
    LaunchedEffect(reorder.dragged) { reorder.follow(step) }

    val toggle = { id: String -> marked = if (id in marked) marked - id else marked + id }
    // By name there is nothing to arrange.
    val movable = phone?.order == Order.Own

    AScreen(
        bar = {
            val any = ids.isNotEmpty()
            ASelBar(
                count = ids.size,
                onClose = nav::back,
                actions = listOf(
                    ABarAction(AkIcon.Star, stringResource(R.string.codes_favorites), enabled = any) {
                        // Only when all of them are favorites already, this takes them out.
                        app.setFavorite(ids, !chosen.all { it.favorite })
                        nav.back()
                    },
                    ABarAction(AkIcon.Move, stringResource(R.string.codes_menu_group), enabled = any) { picking = true },
                    ABarAction(AkIcon.Trash, stringResource(R.string.codes_menu_trash), enabled = any) {
                        app.moveToTrash(ids)
                        nav.back()
                    },
                ),
            )
        },
        nav = {
            ANav(
                listOf(
                    // This page lies over the list: the tab closes it.
                    ANavItem(AkIcon.Otp, stringResource(R.string.common_tab_codes), selected = true, onClick = nav::back),
                    ANavItem(AkIcon.Gear, stringResource(R.string.common_tab_settings), selected = false) { nav.tab(Route.Settings) },
                ),
            )
        },
        snackbar = LocalMessages.current,
        scroll = null,
    ) {
        if (now != null) {
            LazyColumn(Modifier.fillMaxSize(), state = rows, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                if (now.favorites.isNotEmpty()) {
                    item(key = "favorites") { AHeading(stringResource(R.string.codes_favorites), first = true) }
                    part(app, reorder, reorder.placed(now.favorites), ids, movable, toggle)
                }
                if (now.favorites.isNotEmpty() && now.rest.isNotEmpty()) {
                    item(key = "line") { RowLine(Modifier.padding(top = PART_GAP), full = true) }
                }
                part(app, reorder, reorder.placed(now.rest), ids, movable, toggle)
            }
        }
    }

    if (picking && ids.isNotEmpty()) {
        GroupPickerSheet(
            app = app,
            selected = chosen.map { it.groupId }.distinct().singleOrNull(),
            onPick = { groupId ->
                picking = false
                app.setGroup(ids, groupId)
                nav.back()
            },
            onDismiss = { picking = false },
        )
    }
}

/** The favorites or the rest. A row never leaves its part. */
private fun LazyListScope.part(app: AppModel, reorder: Reorder, items: List<OtpItem>, chosen: List<String>, movable: Boolean, onToggle: (String) -> Unit) {
    val order = items.map { it.id }
    itemsIndexed(items, key = { _, item -> item.id }) { i, item ->
        val inHand = reorder.dragged == item.id
        val place = if (inHand) {
            Modifier.zIndex(1f).graphicsLayer { translationY = reorder.shift() }.background(Ak.colors.tile)
        } else {
            Modifier.animateItem()
        }
        ARowLine(line = i > 0 && !inHand && items[i - 1].id !in chosen, modifier = place) {
            ArrangeRow(
                app = app,
                reorder = reorder,
                item = item,
                order = order,
                chosen = item.id in chosen,
                movable = movable && items.size > 1,
                onToggle = { onToggle(item.id) },
            )
        }
    }
}

@Composable
private fun ArrangeRow(app: AppModel, reorder: Reorder, item: OtpItem, order: List<String>, chosen: Boolean, movable: Boolean, onToggle: () -> Unit) {
    val at = order.indexOf(item.id)
    // What a finger drags, TalkBack does with two actions.
    val up = stringResource(R.string.codes_move_up)
    val down = stringResource(R.string.codes_move_down)
    val actions = buildList {
        if (movable && at > 0) add(CustomAccessibilityAction(up) { app.place(item.id, order.getOrNull(at - 2)); true })
        if (movable && at < order.lastIndex) add(CustomAccessibilityAction(down) { app.place(item.id, order[at + 1]); true })
    }
    ARow(
        title = item.service,
        modifier = Modifier.semantics {
            selected = chosen
            if (actions.isNotEmpty()) customActions = actions
        },
        lead = ALead.Custom { Box(Modifier.size(AkSize.icon).border(1.5.dp, Ak.colors.ink3, CircleShape)) },
        sub = item.account.ifBlank { null },
        selected = chosen,
        trailing = if (movable) ({ Handle(app, reorder, item.id, order) }) else null,
        onClick = onToggle,
    )
}

@Composable
private fun Handle(app: AppModel, reorder: Reorder, id: String, order: List<String>) {
    val touch = LocalHapticFeedback.current
    val part by rememberUpdatedState(order)
    // The order before the drag: [part] follows the drag itself.
    var before by remember { mutableStateOf(order) }
    val drop = {
        val new = reorder.order.orEmpty()
        val at = new.indexOf(id)
        reorder.drop()
        if (at < 0 || new == before) reorder.forget() else app.place(id, new.getOrNull(at - 1), onFailed = reorder::forget)
    }
    Box(
        Modifier.size(AkSize.touch).pointerInput(id) {
            detectVerticalDragGestures(
                onDragStart = {
                    before = part
                    reorder.start(id, part)
                    touch.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDragEnd = drop,
                onDragCancel = drop,
                onVerticalDrag = { change, by ->
                    change.consume()
                    reorder.move(by)
                },
            )
        },
        contentAlignment = Alignment.Center,
    ) { AIcon(AkIcon.Drag, tint = Ak.colors.ink) }
}

/** Puts a code after another one; null: at the top of its part. */
private fun AppModel.place(id: String, after: String?, onFailed: () -> Unit = {}) {
    viewModelScope.launch {
        try {
            changing { it.moveItem(id, after) }
        } catch (e: OtpException) {
            onFailed()
            sayFailed(e)
        } catch (_: VaultClosed) {
            onFailed()
            sayFailed()
        }
    }
}

private const val ROWS_ABOVE = 3
private val SCROLL_STEP = 8.dp
