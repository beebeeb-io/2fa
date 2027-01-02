package io.beebeeb.twofa.widget

import android.content.Context

/** Which codes a widget on the home screen shows: ids only, in its own order. The names and tiles are read from the vault each time it is drawn. */
internal object WidgetStore {
    private const val FILE = "widgets"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun ids(ctx: Context, widgetId: Int): List<String> {
        val raw = prefs(ctx).getString("w$widgetId", null) ?: return emptyList()
        return raw.split('\n').filter { it.isNotEmpty() }
    }

    fun save(ctx: Context, widgetId: Int, ids: List<String>) {
        val edit = prefs(ctx).edit()
        if (ids.isEmpty()) edit.remove("w$widgetId") else edit.putString("w$widgetId", ids.joinToString("\n"))
        edit.apply()
    }

    fun forget(ctx: Context, widgetId: Int) {
        prefs(ctx).edit().remove("w$widgetId").apply()
    }
}
