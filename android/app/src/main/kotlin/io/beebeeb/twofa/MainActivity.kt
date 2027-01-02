package io.beebeeb.twofa

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.fragment.app.FragmentActivity
import io.beebeeb.kit.ASecureWindow
import io.beebeeb.kit.BeebeebTheme
import io.beebeeb.kit.LocalCopier
import io.beebeeb.twofa.backup.BackupFile
import io.beebeeb.twofa.widget.WidgetContract
import kotlinx.coroutines.launch

/** The only window of the app. A FragmentActivity, because Android's question for a fingerprint needs one. */
class MainActivity : FragmentActivity() {
    private val app: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before the first frame, on the window itself: no screenshot, no recording and an empty picture in the list of recent apps, on every
        // screen. Sheets, menus and dialogs take this over from the window they were opened from.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge()
        app.takeLinks()
        if (savedInstanceState == null) {
            take(intent)
            // Nothing goes on from an earlier time, so a backup that was cut off is given up.
            val parts = application as TwoFactorApp
            parts.scope.launch { BackupFile(parts).drop() }
        }
        val copy = (application as TwoFactorApp).copy
        // All that those pages copy is secret, so it is always marked and always cleared.
        val copier = { _: String, text: String, _: Boolean -> copy.copyForAccount(text) }
        setContent {
            BeebeebTheme {
                // Counts together with the shared screens that ask for it, so that none of them opens the window up again.
                ASecureWindow()
                CompositionLocalProvider(LocalCopier provides copier) { app.gate.Lock { Pages(app) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun onPause() {
        super.onPause()
        (application as TwoFactorApp).copy.leaving()
    }

    // Android lets an app look at the clipboard only once its window has the focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) (application as TwoFactorApp).copy.clearOld()
    }

    private fun take(intent: Intent) {
        // Android repeats the old intent when the app is opened from the list of recent apps.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when {
            intent.action == Intent.ACTION_VIEW -> app.gate.open(intent)
            // A file or pictures from another app: only addresses come in, and nothing is saved without a tap.
            intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE -> app.takeShared(intent)
            // "Add a code" on a widget: the add sheet comes up over the list.
            intent.action == Intent.ACTION_MAIN && intent.getBooleanExtra(WidgetContract.EXTRA_ADD, false) -> app.openAdd = true
            else -> return
        }
        // The link holds a token, and the extra is for this once: neither stays with the activity.
        setIntent(Intent(Intent.ACTION_MAIN))
    }
}
