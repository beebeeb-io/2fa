package io.beebeeb.twofa.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import io.beebeeb.twofa.TwoFactorApp
import io.beebeeb.twofa.vault.VaultState
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/** The one-code widget on the home screen. It is drawn again by itself when the list changed. */
class OneCodeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdates.ensure(context)
        drawWhenOpen(context, appWidgetIds, WidgetKind.One)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        WidgetUpdates.ensure(context)
        WidgetRenderer.render(context, appWidgetManager, appWidgetId, WidgetKind.One)
    }

    override fun onEnabled(context: Context) {
        WidgetUpdates.ensure(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetStore.forget(context, it) }
    }
}

/** The three-code widget on the home screen; it shows as many whole rows as fit. */
class ThreeCodeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdates.ensure(context)
        drawWhenOpen(context, appWidgetIds, WidgetKind.Three)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        WidgetUpdates.ensure(context)
        WidgetRenderer.render(context, appWidgetManager, appWidgetId, WidgetKind.Three)
    }

    override fun onEnabled(context: Context) {
        WidgetUpdates.ensure(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetStore.forget(context, it) }
    }
}

/** Keeps the process until the vault has answered: Android may end it as soon as onUpdate returns. */
private fun BroadcastReceiver.drawWhenOpen(context: Context, ids: IntArray, kind: WidgetKind) {
    val app = context.applicationContext as? TwoFactorApp ?: return
    val pending = goAsync()
    app.scope.launch {
        try {
            withTimeoutOrNull(8_000L) { app.vault.state.first { it != VaultState.Opening } }
            val manager = AppWidgetManager.getInstance(app) ?: return@launch
            ids.forEach { WidgetRenderer.render(app, manager, it, kind) }
        } finally {
            pending?.finish()
        }
    }
}

/** Watches the vault and the phone's settings while a widget exists, and draws every widget again on a change. */
internal object WidgetUpdates {
    private val started = AtomicBoolean(false)

    fun ensure(ctx: Context) {
        val app = ctx.applicationContext as? TwoFactorApp ?: return
        if (!started.compareAndSet(false, true)) return
        val c = ctx.applicationContext
        app.scope.launch {
            val changes = combine(app.vault.state, app.settings.values) { state, phone ->
                when (state) {
                    VaultState.Opening -> "opening"
                    is VaultState.Closed -> "closed:${state.why}"
                    is VaultState.Open -> {
                        val view = state.view
                        val order = phone?.order
                        val items = view.snapshot.items.joinToString(",") { "${it.id}|${it.service}|${it.tone}|${it.favorite}|$order" }
                        val trash = view.snapshot.trash.joinToString(",") { it.id }
                        "open:$items|$trash:${view.snapshot.items.size}"
                    }
                }
            }.distinctUntilChanged()
            app.scope.launch {
                changes.collect { key ->
                    if (key != "opening") WidgetRenderer.renderAll(c)
                }
            }
        }
        runCatching {
            c.registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    WidgetRenderer.renderAll(context)
                }
            }, IntentFilter().apply {
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            })
        }
    }

}
