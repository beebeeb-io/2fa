package io.beebeeb.twofa.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import io.beebeeb.kit.ASecureWindow
import io.beebeeb.kit.BeebeebTheme
import io.beebeeb.twofa.AppModel

/**
 * The page where the codes of a widget are picked: opened by Android when the widget is put down or edited (the configure step), and by
 * "Pick a code" on the widget. Behind App lock when that is on. Only ids are saved, never a code or an account name.
 */
class WidgetPickActivity : FragmentActivity() {
    private val model: AppModel by viewModels()
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var configuring = false
    private var kind = WidgetKind.One

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge()
        val incoming = intent
        val fromAndroid = incoming?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        widgetId = if (fromAndroid != AppWidgetManager.INVALID_APPWIDGET_ID) fromAndroid
        else incoming?.getIntExtra(WidgetContract.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        configuring = incoming?.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE || fromAndroid != AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider
        kind = if (provider?.className == ThreeCodeWidget::class.java.name) WidgetKind.Three else WidgetKind.One
        setContent {
            BeebeebTheme {
                ASecureWindow()
                model.gate.Lock {
                    WidgetPickScreen(
                        app = model,
                        widgetId = widgetId,
                        kind = kind,
                        onCancel = { finish() },
                        onFinish = ::save,
                        onSkip = ::skip,
                        onClosedClose = ::finishPlaced,
                    )
                }
            }
        }
    }

    private fun save(ids: List<String>) {
        WidgetStore.save(applicationContext, widgetId, ids)
        finishPlaced()
    }

    /** No time-based code to pick: the old choice goes, so the widget says that there are none and takes the next one by itself. */
    private fun skip() {
        WidgetStore.forget(applicationContext, widgetId)
        finishPlaced()
    }

    /** Draws the widgets and closes. In the configure step the answer to Android is that the widget may be put down. */
    private fun finishPlaced() {
        WidgetUpdates.ensure(applicationContext)
        WidgetRenderer.renderAll(applicationContext)
        if (configuring) setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}
