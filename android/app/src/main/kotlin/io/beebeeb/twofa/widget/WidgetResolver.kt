package io.beebeeb.twofa.widget

import android.content.Context
import io.beebeeb.twofa.Order
import io.beebeeb.twofa.PhoneValues
import io.beebeeb.twofa.inOrder
import io.beebeeb.twofa.vault.VaultState
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpKind

internal enum class WidgetKind { One, Three }

internal enum class WholeKind { NoCodes, NoTime, Closed }

/** What one widget shows right now: ids and what the vault says of their names and tiles, never a code or an account name. */
internal sealed interface WidgetContent {
    data object Blank : WidgetContent
    data class Whole(val kind: WholeKind) : WidgetContent
    data class One(val id: String, val item: OtpItem?) : WidgetContent
    data class Rows(val entries: List<Entry>) : WidgetContent

    data class Entry(val id: String, val item: OtpItem?)
}

/** Chooses the codes of a widget and keeps its choice. A widget nobody picked for takes the first time-based codes, favorites first. */
internal object WidgetResolver {
    fun resolve(ctx: Context, widgetId: Int, kind: WidgetKind, state: VaultState, phone: PhoneValues?): WidgetContent {
        val open = when (state) {
            VaultState.Opening -> return WidgetContent.Blank
            is VaultState.Closed -> return WidgetContent.Whole(WholeKind.Closed)
            is VaultState.Open -> state.view
        }
        val own = open.snapshot.items
        val trash = open.snapshot.trash
        if (own.isEmpty() && trash.isEmpty()) {
            // Nothing can come back by itself, so a code added later is taken as the first one.
            WidgetStore.forget(ctx, widgetId)
            return WidgetContent.Whole(WholeKind.NoCodes)
        }
        val ordered = inOrder(open, phone?.order ?: Order.Own, emptyList()).all
            .filter { it.options.kind is OtpKind.Totp }
        val capacity = if (kind == WidgetKind.Three) 3 else 1
        val stored = WidgetStore.ids(ctx, widgetId).take(capacity)
        if (ordered.isEmpty() && stored.isEmpty()) {
            return WidgetContent.Whole(if (own.isEmpty()) WholeKind.NoCodes else WholeKind.NoTime)
        }
        val ids = stored.ifEmpty {
            ordered.take(capacity).map { it.id }.also {
                // Fewer codes than rows: not kept yet, so codes that are added later fill the other rows.
                if (it.size == capacity) WidgetStore.save(ctx, widgetId, it)
            }
        }
        val byId = own.associateBy { it.id }
        fun entry(id: String) = WidgetContent.Entry(id, byId[id]?.takeIf { it.options.kind is OtpKind.Totp })
        if (kind == WidgetKind.One) {
            val first = ids.first()
            return WidgetContent.One(first, entry(first).item)
        }
        return WidgetContent.Rows(ids.map(::entry))
    }
}
