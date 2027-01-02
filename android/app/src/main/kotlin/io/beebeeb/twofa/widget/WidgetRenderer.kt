package io.beebeeb.twofa.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import io.beebeeb.twofa.R
import io.beebeeb.twofa.TwoFactorApp
import io.beebeeb.twofa.ui.LARGE_TEXT

/** Draws one widget: names and tiles only, in the colours of the phone. Large text drops the tiles and picks another layout. */
internal object WidgetRenderer {
    fun renderAll(ctx: Context) {
        val c = ctx.applicationContext
        // Null on a device without widgets.
        val manager = AppWidgetManager.getInstance(c) ?: return
        manager.getAppWidgetIds(ComponentName(c, OneCodeWidget::class.java)).forEach { render(c, manager, it, WidgetKind.One) }
        manager.getAppWidgetIds(ComponentName(c, ThreeCodeWidget::class.java)).forEach { render(c, manager, it, WidgetKind.Three) }
    }

    fun render(ctx: Context, manager: AppWidgetManager, widgetId: Int, kind: WidgetKind) {
        val app = ctx.applicationContext as? TwoFactorApp ?: return
        val large = ctx.resources.configuration.fontScale >= LARGE_TEXT
        val content = WidgetResolver.resolve(ctx, widgetId, kind, app.vault.state.value, app.settings.values.value)
        if (content is WidgetContent.Blank) return
        val views = when (kind) {
            WidgetKind.One -> one(ctx, widgetId, content, large)
            WidgetKind.Three -> three(ctx, manager, widgetId, content, large)
        } ?: return
        manager.updateAppWidget(widgetId, views)
    }

    private fun one(ctx: Context, widgetId: Int, content: WidgetContent, large: Boolean): RemoteViews? {
        val layout = if (large) R.layout.widget_small_large else R.layout.widget_small
        val views = RemoteViews(ctx.packageName, layout)
        when (content) {
            is WidgetContent.Whole -> {
                views.setViewVisibility(R.id.widget_tile, View.GONE)
                showIcon(ctx, views, R.id.widget_icon, content.kind == WholeKind.Closed, large)
                val text = when (content.kind) {
                    WholeKind.NoCodes -> R.string.widget_no_codes
                    WholeKind.NoTime -> R.string.widget_no_time
                    WholeKind.Closed -> R.string.widget_closed_short
                }
                val action = when (content.kind) {
                    WholeKind.Closed -> R.string.widget_open_app
                    else -> R.string.widget_add_code
                }
                views.setTextViewText(R.id.widget_name, ctx.getString(text))
                // A message is never cut, only a name.
                views.setInt(R.id.widget_name, "setMaxLines", 3)
                views.setTextViewText(R.id.widget_action, ctx.getString(action))
                val pi = WidgetContract.app(ctx, widgetId, 0, add = content.kind != WholeKind.Closed)
                views.setOnClickPendingIntent(R.id.widget_root, pi)
                views.setOnClickPendingIntent(R.id.widget_action, pi)
                views.setContentDescription(R.id.widget_action, ctx.getString(action))
                views.setContentDescription(R.id.widget_root, ctx.getString(text) + ". " + ctx.getString(action))
            }
            is WidgetContent.One -> {
                val item = content.item
                if (item == null) {
                    views.setViewVisibility(R.id.widget_tile, View.GONE)
                    showIcon(ctx, views, R.id.widget_icon, false, large)
                    views.setTextViewText(R.id.widget_name, ctx.getString(if (large) R.string.widget_gone_short else R.string.widget_gone))
                    views.setInt(R.id.widget_name, "setMaxLines", 3)
                    views.setTextViewText(R.id.widget_action, ctx.getString(R.string.widget_pick_code))
                    val pi = WidgetContract.pick(ctx, widgetId, 0)
                    views.setOnClickPendingIntent(R.id.widget_root, pi)
                    views.setOnClickPendingIntent(R.id.widget_action, pi)
                    views.setContentDescription(R.id.widget_action, ctx.getString(R.string.widget_pick_code))
                    views.setContentDescription(R.id.widget_root, ctx.getString(R.string.widget_gone) + ". " + ctx.getString(R.string.widget_pick_code))
                } else {
                    views.setViewVisibility(R.id.widget_tile, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_icon, View.GONE)
                    val tone = item.tone.toInt()
                    views.setImageViewBitmap(R.id.widget_tile, WidgetPictures.tile(ctx, item.letter, tone, 40))
                    views.setTextViewText(R.id.widget_name, item.service)
                    views.setInt(R.id.widget_name, "setMaxLines", if (large) 2 else 1)
                    views.setTextViewText(R.id.widget_action, ctx.getString(R.string.widget_show_code))
                    val pi = WidgetContract.code(ctx, widgetId, 0, item.id, item.service, item.letter, tone)
                    views.setOnClickPendingIntent(R.id.widget_root, pi)
                    views.setOnClickPendingIntent(R.id.widget_action, pi)
                    val spoken = ctx.getString(R.string.widget_show_for, item.service)
                    views.setContentDescription(R.id.widget_action, spoken)
                    views.setContentDescription(R.id.widget_root, spoken)
                }
            }
            else -> return null
        }
        return views
    }

    private fun three(ctx: Context, manager: AppWidgetManager, widgetId: Int, content: WidgetContent, large: Boolean): RemoteViews? {
        return when (content) {
            is WidgetContent.Whole -> {
                val layout = if (large) R.layout.widget_wide_whole_large else R.layout.widget_wide_whole
                val views = RemoteViews(ctx.packageName, layout)
                showIcon(ctx, views, R.id.widget_icon, content.kind == WholeKind.Closed, large)
                val text = when (content.kind) {
                    WholeKind.NoCodes -> R.string.widget_no_codes
                    WholeKind.NoTime -> R.string.widget_no_time
                    WholeKind.Closed -> R.string.widget_closed_long
                }
                val action = when (content.kind) {
                    WholeKind.Closed -> R.string.widget_open_app
                    else -> R.string.widget_add_code
                }
                views.setTextViewText(R.id.widget_name, ctx.getString(text))
                views.setTextViewText(R.id.widget_action, ctx.getString(action))
                val pi = WidgetContract.app(ctx, widgetId, 0, add = content.kind != WholeKind.Closed)
                views.setOnClickPendingIntent(R.id.widget_root, pi)
                views.setOnClickPendingIntent(R.id.widget_action, pi)
                views.setContentDescription(R.id.widget_action, ctx.getString(action))
                views
            }
            is WidgetContent.Rows -> {
                val size = manager.getAppWidgetOptions(widgetId)
                // The lowest height is the phone on its side, the highest is the phone upright.
                RemoteViews(
                    rows(ctx, widgetId, content, large, fit(size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))),
                    rows(ctx, widgetId, content, large, fit(size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))),
                )
            }
            else -> null
        }
    }

    /** Whole rows only: 14 of padding, 56 for a row, 1 for a line between two. Three when the launcher does not say. */
    private fun fit(height: Int): Int = if (height <= 0) 3 else ((height - 13) / 57).coerceIn(1, 3)

    private fun rows(ctx: Context, widgetId: Int, content: WidgetContent.Rows, large: Boolean, fit: Int): RemoteViews {
        val layout = if (large) R.layout.widget_wide_large else R.layout.widget_wide
        val views = RemoteViews(ctx.packageName, layout)
        val rows = content.entries.take(fit)
        for (i in 0 until 3) {
            val rowId = rowIds[i]
            val divId = divIds.getOrNull(i)
            if (i >= rows.size) {
                views.setViewVisibility(rowId, View.GONE)
                if (divId != null) views.setViewVisibility(divId, View.GONE)
                continue
            }
            views.setViewVisibility(rowId, View.VISIBLE)
            if (divId != null) views.setViewVisibility(divId, if (i < rows.size - 1) View.VISIBLE else View.GONE)
            val entry = rows[i]
            val item = entry.item
            if (item == null) {
                views.setViewVisibility(tileIds[i], View.GONE)
                showIcon(ctx, views, iconIds[i], false, large)
                views.setTextViewText(nameIds[i], ctx.getString(R.string.widget_gone_short))
                views.setViewVisibility(nameIds[i], View.GONE)
                views.setViewVisibility(goneIds[i], View.VISIBLE)
                views.setTextViewText(actionIds[i], ctx.getString(R.string.widget_pick_code))
                val pi = WidgetContract.pick(ctx, widgetId, i)
                views.setOnClickPendingIntent(rowId, pi)
                views.setOnClickPendingIntent(actionIds[i], pi)
                views.setContentDescription(actionIds[i], ctx.getString(R.string.widget_pick_code))
                views.setContentDescription(rowId, ctx.getString(R.string.widget_gone_short) + ". " + ctx.getString(R.string.widget_pick_code))
            } else {
                views.setViewVisibility(tileIds[i], View.VISIBLE)
                views.setViewVisibility(iconIds[i], View.GONE)
                val tone = item.tone.toInt()
                views.setImageViewBitmap(tileIds[i], WidgetPictures.tile(ctx, item.letter, tone, 32))
                views.setTextViewText(nameIds[i], item.service)
                views.setViewVisibility(goneIds[i], View.GONE)
                views.setViewVisibility(nameIds[i], View.VISIBLE)
                views.setTextViewText(actionIds[i], ctx.getString(R.string.widget_show_code))
                val pi = WidgetContract.code(ctx, widgetId, i, item.id, item.service, item.letter, tone)
                views.setOnClickPendingIntent(rowId, pi)
                views.setOnClickPendingIntent(actionIds[i], pi)
                val spoken = ctx.getString(R.string.widget_show_for, item.service)
                views.setContentDescription(actionIds[i], spoken)
                views.setContentDescription(rowId, spoken)
            }
        }
        return views
    }

    private fun showIcon(ctx: Context, views: RemoteViews, iconId: Int, lock: Boolean, large: Boolean) {
        if (large) {
            views.setViewVisibility(iconId, View.GONE)
            return
        }
        views.setViewVisibility(iconId, View.VISIBLE)
        views.setImageViewResource(iconId, if (lock) R.drawable.widget_ic_lock else R.drawable.widget_ic_otp)
    }

    private val rowIds = intArrayOf(R.id.widget_row0, R.id.widget_row1, R.id.widget_row2)
    private val divIds = intArrayOf(R.id.widget_div0, R.id.widget_div1)
    private val tileIds = intArrayOf(R.id.widget_tile0, R.id.widget_tile1, R.id.widget_tile2)
    private val iconIds = intArrayOf(R.id.widget_icon0, R.id.widget_icon1, R.id.widget_icon2)
    private val nameIds = intArrayOf(R.id.widget_name0, R.id.widget_name1, R.id.widget_name2)
    private val goneIds = intArrayOf(R.id.widget_gone0, R.id.widget_gone1, R.id.widget_gone2)
    private val actionIds = intArrayOf(R.id.widget_action0, R.id.widget_action1, R.id.widget_action2)
}
