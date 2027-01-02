package io.beebeeb.twofa.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.ASecureWindow
import io.beebeeb.kit.BeebeebTheme
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.MainActivity
import io.beebeeb.twofa.R
import io.beebeeb.twofa.TwoFactorApp
import io.beebeeb.twofa.account.Proved
import io.beebeeb.twofa.vault.VaultState
import uniffi.beebeeb_uniffi.OtpKind

/**
 * The window a tap on a widget opens: its own task, out of the app switcher and with its screen kept from snapshots.
 * It asks the proof first, with the code's service, and only after that reads the vault.
 */
class WidgetTapActivity : FragmentActivity() {
    private val model: AppModel by viewModels()
    private var armed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge()
        val codeId = intent?.getStringExtra(WidgetContract.EXTRA_CODE_ID)
        val service = intent?.getStringExtra(WidgetContract.EXTRA_SERVICE).orEmpty()
        val letter = intent?.getStringExtra(WidgetContract.EXTRA_LETTER).orEmpty()
        val tone = intent?.getIntExtra(WidgetContract.EXTRA_TONE, 1) ?: 1
        if (codeId.isNullOrEmpty()) {
            finish()
            return
        }
        setContent {
            BeebeebTheme {
                ASecureWindow()
                // At every tap, with App lock on or off, also when the app was opened a moment ago.
                AskProof(this, model) {
                    ProvedFlow(this, model, codeId, service, letter, tone)
                }
            }
        }
    }

    internal fun armClose() {
        armed = true
    }

    internal fun close() {
        armed = false
        finish()
    }

    override fun onPause() {
        super.onPause()
        (application as TwoFactorApp).copy.leaving()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) (application as TwoFactorApp).copy.clearOld()
    }

    override fun onStop() {
        super.onStop()
        if (armed && !isChangingConfigurations) {
            armed = false
            finish()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        close()
    }
}

/** At every tap, with App lock on or off: who it is. Without a screen lock on the phone: the page of App lock when that is closed, else a plain question. */
@Composable
private fun AskProof(activity: WidgetTapActivity, model: AppModel, content: @Composable () -> Unit) {
    var proved by remember { mutableStateOf(false) }
    var askPlain by remember { mutableStateOf(false) }
    var lockPage by remember { mutableStateOf(false) }
    val service = activity.intent?.getStringExtra(WidgetContract.EXTRA_SERVICE).orEmpty()

    // From the answer on the window closes when it leaves the screen, also when that happens before the code stands there.
    val open = {
        activity.armClose()
        proved = true
    }

    LaunchedEffect(Unit) {
        // The service is in it: on the widget with three codes a finger can land on the wrong row.
        val title = if (service.isBlank()) activity.getString(R.string.widget_show_code) else activity.getString(R.string.widget_show_for, service)
        when (model.gate.prove(activity, title)) {
            Proved.Yes -> open()
            Proved.No -> activity.close()
            Proved.NoLock -> if (model.gate.locked.value) lockPage = true else askPlain = true
        }
    }

    if (askPlain && !proved) {
        ADialog(
            title = stringResource(R.string.widget_ask_title, service),
            onDismiss = { activity.close() },
            text = stringResource(R.string.common_no_screen_lock),
            actions = listOf(
                ADialogAction(label = stringResource(R.string.common_cancel)) { activity.close() },
                ADialogAction(label = stringResource(R.string.widget_show_code)) {
                    askPlain = false
                    // App lock can close while this question stands here.
                    if (model.gate.locked.value) lockPage = true else open()
                },
            ),
        )
    }

    if (lockPage && !proved) {
        // App lock is closed and the phone has no screen lock any more: its own page says what to do, and goes on once it is open.
        model.gate.Lock { LaunchedEffect(Unit) { open() } }
    }

    if (proved) content()
}

/** After the proof: the vault is read now, and only now. */
@Composable
private fun ProvedFlow(
    activity: WidgetTapActivity,
    model: AppModel,
    codeId: String,
    service: String,
    letter: String,
    tone: Int,
) {
    val state by model.vault.state.collectAsState()
    when (val s = state) {
        VaultState.Opening -> WidgetCodeScreen(
            activity = activity,
            model = model,
            codeId = codeId,
            item = null,
            service = service,
            letter = letter,
            tone = tone,
            opening = true,
        )
        is VaultState.Closed -> {
            LaunchedEffect(Unit) {
                WidgetUpdates.ensure(activity)
                WidgetRenderer.renderAll(activity)
            }
            ADialog(
                title = stringResource(R.string.widget_closed_long),
                onDismiss = { activity.close() },
                text = stringResource(R.string.widget_closed_dialog_text),
                actions = listOf(
                    ADialogAction(label = stringResource(R.string.common_cancel)) { activity.close() },
                    ADialogAction(label = stringResource(R.string.widget_open_app)) {
                        activity.startActivity(
                            Intent(activity, MainActivity::class.java)
                                .setAction(Intent.ACTION_MAIN)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        activity.close()
                    },
                ),
            )
        }
        is VaultState.Open -> {
            val found = s.view.snapshot.items.firstOrNull { it.id == codeId && it.options.kind is OtpKind.Totp }
            if (found == null) {
                LaunchedEffect(codeId) {
                    WidgetUpdates.ensure(activity)
                    WidgetRenderer.renderAll(activity)
                    // The code is gone: the page where another one is picked. Without an id that page closes itself.
                    val widgetId = activity.intent?.getIntExtra(WidgetContract.EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                        ?: AppWidgetManager.INVALID_APPWIDGET_ID
                    activity.startActivity(WidgetContract.pickIntent(activity, widgetId))
                    activity.close()
                }
            } else {
                WidgetCodeScreen(
                    activity = activity,
                    model = model,
                    codeId = codeId,
                    item = found,
                    service = found.service,
                    letter = found.letter,
                    tone = found.tone.toInt(),
                    opening = false,
                )
            }
        }
    }
}
