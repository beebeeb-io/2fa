package io.beebeeb.twofa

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
import io.beebeeb.twofa.backup.BackupFile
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
        if (savedInstanceState == null) {
            take(intent)
            // Nothing goes on from an earlier time, so a backup that was cut off is given up.
            val parts = application as TwoFactorApp
            parts.scope.launch { BackupFile(parts).drop() }
        }
        setContent {
            BeebeebTheme {
                // Counts together with the shared screens that ask for it, so that none of them opens the window up again.
                ASecureWindow()
                app.gate.Lock { Pages(app) }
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
        // Android repeats the old link when the app is opened from the list of recent apps.
        if (intent.action != Intent.ACTION_VIEW || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        app.gate.open(intent)
        // The link holds a token: it does not stay with the activity.
        setIntent(Intent(Intent.ACTION_MAIN))
    }
}
