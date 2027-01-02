package io.beebeeb.twofa.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.beebeeb.twofa.MainActivity

/** What the home screen's taps carry to the window of this app: ids and what the widget already shows, never a code. */
internal object WidgetContract {
    const val EXTRA_WIDGET_ID = "io.beebeeb.twofa.widget.WIDGET_ID"
    const val EXTRA_CODE_ID = "io.beebeeb.twofa.widget.CODE_ID"
    const val EXTRA_SERVICE = "io.beebeeb.twofa.widget.SERVICE"
    const val EXTRA_LETTER = "io.beebeeb.twofa.widget.LETTER"
    const val EXTRA_TONE = "io.beebeeb.twofa.widget.TONE"
    const val EXTRA_ADD = "io.beebeeb.twofa.widget.ADD"

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /** A tap on a code: the window of this app, in a task of its own, where it asks who it is first. */
    fun code(ctx: Context, widgetId: Int, slot: Int, codeId: String, service: String, letter: String, tone: Int): PendingIntent {
        val intent = Intent(ctx, WidgetTapActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(EXTRA_WIDGET_ID, widgetId)
            .putExtra(EXTRA_CODE_ID, codeId)
            .putExtra(EXTRA_SERVICE, service)
            .putExtra(EXTRA_LETTER, letter)
            .putExtra(EXTRA_TONE, tone)
        return PendingIntent.getActivity(ctx, request(widgetId, slot, 0), intent, FLAGS)
    }

    /** The page where a widget's codes are picked, in a task of its own that starts empty: an open page of another widget never comes back. */
    fun pickIntent(ctx: Context, widgetId: Int): Intent = Intent(ctx, WidgetPickActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        .putExtra(EXTRA_WIDGET_ID, widgetId)

    /** A tap on "Pick a code". */
    fun pick(ctx: Context, widgetId: Int, slot: Int): PendingIntent =
        PendingIntent.getActivity(ctx, request(widgetId, slot, 2), pickIntent(ctx, widgetId), FLAGS)

    /** A tap that opens the app: add a code ([add], the add sheet opens over the list), or see why the codes can't be opened. */
    fun app(ctx: Context, widgetId: Int, slot: Int, add: Boolean = false): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_ADD, add)
        return PendingIntent.getActivity(ctx, request(widgetId, slot, 1), intent, FLAGS)
    }

    private fun request(widgetId: Int, slot: Int, mode: Int): Int =
        widgetId * 32 + (mode and 3) * 8 + slot.coerceIn(0, 7)
}
