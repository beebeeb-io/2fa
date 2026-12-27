package io.beebeeb.twofa.codes

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import uniffi.beebeeb_uniffi.OtpItem

/**
 * Dragging a row up and down within its own part of the list: the favorites or the rest. The row follows the finger, the others make room.
 * The keys of the rows are the ids of the codes.
 */
@Stable
internal class Reorder(private val rows: LazyListState) {
    /** The row in the hand. */
    var dragged by mutableStateOf<String?>(null)
        private set

    /** The part that is being arranged, in its new order, until the vault has it. */
    var order by mutableStateOf<List<String>?>(null)
        private set

    /** Where the top of the row would be if it stuck to the finger, measured like the rows of the list. */
    private var top by mutableFloatStateOf(0f)

    fun placed(items: List<OtpItem>): List<OtpItem> {
        val ids = order ?: return items
        val known = items.associateBy { it.id }
        // The other part of the list.
        if (ids.none(known::containsKey)) return items
        return merged(ids, items.map { it.id }).map(known::getValue)
    }

    /** The vault has something new while a row is in the hand: a sync. The drag goes on with it, or ends when its own code left the part. */
    fun meet(vararg parts: List<String>) {
        val id = dragged ?: return
        val ids = order ?: return
        val part = parts.find { id in it }
        if (part == null || part.size > 1 && part.none { it != id && it in ids }) {
            dragged = null
            order = null
        } else {
            order = merged(ids, part)
        }
    }

    /** [ids] as the hand put them, with what the vault has now: a new code behind the one it follows there, and nothing that is gone. */
    private fun merged(ids: List<String>, now: List<String>): List<String> {
        val there = now.toHashSet()
        val known = ids.toHashSet()
        val all = ids.filterTo(mutableListOf()) { it in there }
        now.forEachIndexed { i, id -> if (id !in known) all.add(if (i == 0) 0 else all.indexOf(now[i - 1]) + 1, id) }
        return all
    }

    fun start(id: String, part: List<String>) {
        val row = row(id) ?: return
        top = row.offset.toFloat()
        order = part
        dragged = id
    }

    fun move(by: Float) {
        top += by
    }

    fun drop() {
        dragged = null
    }

    fun forget() {
        if (dragged == null) order = null
    }

    /** How far the row in the hand is drawn from its place. At the ends of its part it stays where it is. */
    fun shift(): Float {
        val id = dragged ?: return 0f
        val ids = order ?: return 0f
        val row = row(id) ?: return 0f
        var by = top - row.offset
        if (id == ids.first()) by = by.coerceAtLeast(0f)
        if (id == ids.last()) by = by.coerceAtMost(0f)
        return by
    }

    /** Runs while a row is in the hand: once a frame, because the list has to lay itself out before the next step can be measured. */
    suspend fun follow(step: Float) {
        while (dragged != null) {
            withFrameNanos { }
            val id = dragged ?: return
            val ids = order ?: return
            val at = ids.indexOf(id)
            val row = row(id) ?: continue
            val end = top + row.size
            val before = ids.getOrNull(at - 1)
            val after = ids.getOrNull(at + 1)
            val info = rows.layoutInfo
            if (before != null && top < info.viewportStartOffset + info.beforeContentPadding) {
                rows.scrollBy(-step)
            } else if (after != null && end > info.viewportEndOffset - info.afterContentPadding) {
                rows.scrollBy(step)
            }
            val above = before?.let(::row)
            val below = after?.let(::row)
            // A swap that is not laid out yet shows a neighbour on the wrong side: then this waits a frame.
            if (above != null && above.offset < row.offset && top < above.offset + above.size / 2f) {
                swap(ids, at, at - 1, row, above)
            } else if (below != null && below.offset > row.offset && end > below.offset + below.size / 2f) {
                swap(ids, at, at + 1, row, below)
            }
        }
    }

    private fun swap(ids: List<String>, from: Int, to: Int, row: LazyListItemInfo, other: LazyListItemInfo) {
        // The list holds on to its first row by key. Without this it would scroll along with that row.
        val first = rows.firstVisibleItemIndex
        if (row.index == first || other.index == first) rows.requestScrollToItem(first, rows.firstVisibleItemScrollOffset)
        order = ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun row(id: String): LazyListItemInfo? = rows.layoutInfo.visibleItemsInfo.find { it.key == id }
}
