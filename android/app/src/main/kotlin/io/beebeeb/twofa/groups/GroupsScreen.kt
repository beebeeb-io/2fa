package io.beebeeb.twofa.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ARowLine
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASheet
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.vault.VaultClosed
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpGroup

/** The groups in the order of the person: making, renaming, moving and deleting them. */
@Composable
fun GroupsScreen(app: AppModel, nav: Nav) {
    val codes by app.list.collectAsStateWithLifecycle()
    val groups = codes?.groups.orEmpty()
    val list = rememberLazyListState()
    val order = remember(list) { GroupOrder(list) }
    val scope = rememberCoroutineScope()
    val touch = LocalHapticFeedback.current

    var editing by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    // The vault has the new order, or something else changed: what it says goes.
    LaunchedEffect(groups) { order.follow(groups.map { it.id }) }
    LaunchedEffect(groups.isEmpty()) { if (codes != null && groups.isEmpty()) editing = false }
    // Another phone deleted the group whose name is being changed: the dialog closes.
    LaunchedEffect(codes) {
        if (codes != null && renaming != null && groups.none { it.id == renaming }) {
            renaming = null
            app.say(R.string.common_group_gone)
        }
    }

    val rows = order.of(groups)
    val current by rememberUpdatedState(rows)

    fun move(id: String, ids: List<String>) {
        if (ids == groups.map { it.id }) {
            order.ids = null
            return
        }
        order.ids = ids
        val after = ids.take(ids.indexOf(id)).lastOrNull { other -> groups.any { it.id == other } }
        scope.launch {
            try {
                app.changing { it.moveGroup(id, after) }
            } catch (e: OtpException) {
                order.ids = null
                app.sayFailed(e, R.string.common_group_gone)
            } catch (_: VaultClosed) {
                order.ids = null
                app.sayFailed()
            }
        }
    }

    AScreen(
        bar = {
            ABar(
                title = stringResource(R.string.detail_groups),
                scrolled = list.canScrollBackward,
                onBack = nav::back,
                textAction = if (groups.isEmpty()) {
                    null
                } else {
                    ATextAction(stringResource(if (editing) R.string.common_done else R.string.common_edit)) { editing = !editing }
                },
            )
        },
        snackbar = LocalMessages.current,
        scroll = null,
    ) {
        when {
            codes == null -> Unit
            groups.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.weight(1f))
                AEmpty(
                    AkIcon.Folder,
                    stringResource(R.string.detail_no_groups),
                    text = stringResource(R.string.detail_no_groups_text),
                    action = { ABtn(stringResource(R.string.detail_new_group), onClick = { naming = true }, size = ABtnSize.Medium) },
                )
                Spacer(Modifier.weight(1f))
            }
            else -> {
                AutoScroll(order)
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                    itemsIndexed(rows, key = { _, group -> group.id }) { i, group ->
                        val lifted = order.dragged == group.id
                        val place = if (lifted) {
                            Modifier.zIndex(1f).graphicsLayer { translationY = order.shift() }.background(Ak.colors.sel)
                        } else {
                            Modifier.animateItem()
                        }
                        ARowLine(line = i > 0 && !lifted, modifier = place) {
                            val count = group.count.toInt()
                            val sub = pluralStringResource(R.plurals.detail_codes, count, count)
                            if (editing) {
                                val offered = steps(rows.map { it.id }, group.id) { move(group.id, it) }
                                ARow(
                                    group.name,
                                    Modifier.semantics(mergeDescendants = true) { customActions = offered },
                                    lead = ALead.Tile(AkIcon.Folder),
                                    sub = sub,
                                    trailing = {
                                        Handle(
                                            id = group.id,
                                            onStart = {
                                                touch.performHapticFeedback(HapticFeedbackType.LongPress)
                                                order.start(group.id, current.map { it.id })
                                            },
                                            onDrag = { if (order.drag(it)) touch.performHapticFeedback(HapticFeedbackType.SegmentTick) },
                                            onEnd = { order.drop()?.let { move(group.id, it) } },
                                            onCancel = order::cancel,
                                        )
                                    },
                                )
                            } else {
                                ARow(
                                    group.name,
                                    lead = ALead.Tile(AkIcon.Folder),
                                    sub = sub,
                                    onMore = { menuFor = group.id },
                                    onClick = { menuFor = group.id },
                                )
                            }
                        }
                    }
                    item(key = NEW) {
                        ARowLine(line = true) {
                            ARow(
                                stringResource(R.string.detail_new_group),
                                lead = ALead.Tile(AkIcon.Plus),
                                enabled = !editing,
                                onClick = { naming = true },
                            )
                        }
                    }
                }
            }
        }
    }

    groups.find { it.id == menuFor }?.let { group ->
        val count = group.count.toInt()
        ASheet(
            onDismiss = { menuFor = null },
            title = group.name,
            sub = pluralStringResource(R.plurals.detail_codes, count, count),
            lead = ALead.Tile(AkIcon.Folder),
        ) {
            ARow(stringResource(R.string.detail_rename), lead = ALead.Icon(AkIcon.Edit), onClick = {
                menuFor = null
                renaming = group.id
            })
            ARow(stringResource(R.string.detail_delete), lead = ALead.Icon(AkIcon.Trash), danger = true, onClick = {
                menuFor = null
                deleting = group.id
            })
        }
    }

    if (naming) GroupNameDialog(app, rename = null, onDone = { naming = false }, onDismiss = { naming = false })

    groups.find { it.id == renaming }?.let { group ->
        GroupNameDialog(app, rename = group, onDone = { renaming = null }, onDismiss = { renaming = null })
    }

    groups.find { it.id == deleting }?.let { group ->
        val count = group.count.toInt()
        ADialog(
            title = stringResource(R.string.detail_delete_group, group.name),
            onDismiss = { deleting = null },
            actions = listOf(
                ADialogAction(stringResource(R.string.common_cancel)) { deleting = null },
                ADialogAction(stringResource(R.string.detail_delete), danger = true) {
                    deleting = null
                    app.change(R.string.common_group_gone) { it.deleteGroup(group.id) }
                },
            ),
            text = if (count == 0) null else pluralStringResource(R.plurals.detail_delete_group_text, count, count),
        )
    }
}

/** What TalkBack offers in the place of dragging. */
@Composable
private fun steps(ids: List<String>, id: String, onMove: (List<String>) -> Unit): List<CustomAccessibilityAction> {
    val up = stringResource(R.string.detail_move_up)
    val down = stringResource(R.string.detail_move_down)
    val at = ids.indexOf(id)
    return listOfNotNull(
        CustomAccessibilityAction(up) { onMove(ids.swapped(at, at - 1)); true }.takeIf { at > 0 },
        CustomAccessibilityAction(down) { onMove(ids.swapped(at, at + 1)); true }.takeIf { at < ids.lastIndex },
    )
}

@Composable
private fun Handle(id: String, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit, onCancel: () -> Unit) {
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    Box(
        // In the column where the row has its three dots.
        Modifier.offset(x = 12.dp).size(AkSize.touch).pointerInput(id) {
            detectVerticalDragGestures(
                onDragStart = { start() },
                onDragEnd = { end() },
                onDragCancel = { cancel() },
                onVerticalDrag = { change, by ->
                    change.consume()
                    drag(by)
                },
            )
        },
        contentAlignment = Alignment.Center,
    ) { AIcon(AkIcon.Drag, size = 20.dp, tint = Ak.colors.glyph) }
}

/** Moves the list while a group is held at its top or bottom. */
@Composable
private fun AutoScroll(order: GroupOrder) {
    val most = with(LocalDensity.current) { 12.dp.toPx() }
    val dragged = order.dragged
    LaunchedEffect(dragged) {
        while (dragged != null) {
            withFrameNanos { }
            val by = order.over().coerceIn(-most, most)
            if (by != 0f) {
                order.list.scrollBy(by)
                order.settle()
            }
        }
    }
}

/** The order while a group is being moved, and until the vault has it. */
@Stable
private class GroupOrder(val list: LazyListState) {
    /** Null: the order of the vault. */
    var ids by mutableStateOf<List<String>?>(null)
    var dragged by mutableStateOf<String?>(null)
        private set

    /** Where the top of the dragged row is, from the top of the list. */
    private var top by mutableFloatStateOf(0f)

    fun of(groups: List<OtpGroup>): List<OtpGroup> {
        val order = ids ?: return groups
        val place = order.withIndex().associate { (i, id) -> id to i }
        // A group that came in meanwhile stands at the end until the hand lets go.
        return groups.sortedBy { place[it.id] ?: Int.MAX_VALUE }
    }

    fun start(id: String, now: List<String>) {
        val row = row(id) ?: return
        ids = now
        top = row.offset.toFloat()
        dragged = id
    }

    /** True when the row changed places. */
    fun drag(by: Float): Boolean {
        if (dragged == null) return false
        top += by
        return settle()
    }

    /** The order to keep. Null when nothing was being moved. */
    fun drop(): List<String>? = ids.takeIf { dragged != null }.also { dragged = null }

    fun cancel() {
        dragged = null
        ids = null
    }

    /** The vault changed. A drag goes on with the groups there are now; when the one in the hand is gone, it is over. */
    fun follow(now: List<String>) {
        val held = dragged
        if (held == null || held !in now) return cancel()
        val before = ids ?: return
        ids = before.filter { it in now } + now.filterNot { it in before }
    }

    /** How far the row is drawn from its place in the list. */
    fun shift(): Float = row(dragged ?: return 0f)?.let { top - it.offset } ?: 0f

    /** How far the row sticks out of the list: below zero at the top. */
    fun over(): Float {
        val row = row(dragged ?: return 0f) ?: return 0f
        val info = list.layoutInfo
        val end = (info.viewportEndOffset - info.afterContentPadding).toFloat()
        return when {
            top < 0f -> top
            top + row.size > end -> top + row.size - end
            else -> 0f
        }
    }

    /** Changes places with the row above or below as soon as the middle of the one that is held has passed the middle of the other. */
    fun settle(): Boolean {
        val id = dragged ?: return false
        val now = ids ?: return false
        val row = row(id) ?: return false
        val at = now.indexOf(id)
        val middle = top + row.size / 2f
        val above = now.getOrNull(at - 1)?.let(::row)
        val below = now.getOrNull(at + 1)?.let(::row)
        val to = when {
            // Before the list is laid out again a neighbour can still lie on the other side.
            below != null && below.offset > row.offset && middle > below.offset + below.size / 2f -> at + 1
            above != null && above.offset < row.offset && middle < above.offset + above.size / 2f -> at - 1
            else -> return false
        }
        // The list holds on to its first row; when that one moves, the list must stay where it is.
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull()?.key
        if (first == id || first == now[to]) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        ids = now.swapped(at, to)
        return true
    }

    private fun row(id: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.find { it.key == id }
}

private fun <T> List<T>.swapped(a: Int, b: Int): List<T> = toMutableList().also {
    it[a] = this[b]
    it[b] = this[a]
}

private const val NEW = "new"
