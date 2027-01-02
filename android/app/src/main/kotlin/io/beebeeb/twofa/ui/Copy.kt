package io.beebeeb.twofa.ui

import android.app.Notification
import android.app.Service
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.beebeeb.twofa.R
import io.beebeeb.twofa.TwoFactorApp
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Copies a code or a setup key: marked as sensitive, so that Android hides it in its preview, and off the clipboard after 30 seconds.
 * The shared account pages copy through here too ([copyForAccount]).
 *
 * While the app is in front a timer is enough. When the person goes on to the other app, which is what a code is copied for, Android freezes
 * this app within seconds and the timer with it. [CopyService], a foreground service of Android's kind "short service", keeps it running
 * for the seconds that are left. It is started at the moment the app leaves the front, which Android allows, and only when something waits.
 *
 * "Only when it is still ours": every copy carries a mark. In front the clipboard is asked whose copy it holds, and what somebody else copied
 * stays. From the background Android 10 and later let no app look at the clipboard; then it is emptied, because a setup key that stays is
 * worse than copying something twice.
 *
 * Used on the main thread.
 */
class Copy(private val app: Context, private val scope: CoroutineScope) {
    private val clipboard = app.getSystemService(ClipboardManager::class.java)
    private var timer: Job? = null
    private var clearAt = 0L
    private var mark: String? = null

    private val waits = MutableStateFlow(false)

    /** Something of ours is on the clipboard and has to go. */
    val waiting: StateFlow<Boolean> = waits.asStateFlow()

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            /** In case Android stopped everything in between. */
            override fun onStart(owner: LifecycleOwner) {
                if (waits.value && SystemClock.elapsedRealtime() >= clearAt) clear()
            }
        })
        // Android tells this only while the app is in front, and that is when it matters: another copy made here is not ours to clear.
        clipboard?.addPrimaryClipChangedListener {
            val now = description()
            if (waits.value && now != null && now.mark() != mark) forget()
        }
    }

    /** The app leaves the front. At the pause and not later: whoever swipes the app away ends it within a second, unless the service runs. */
    fun leaving() {
        if (waits.value) CopyService.start(app)
    }

    /** What an earlier run of this app could not empty any more. Only the mark is read, so Android shows no "pasted from your clipboard". */
    fun clearOld() {
        if (waits.value || description()?.mark() == null) return
        try {
            clipboard?.clearPrimaryClip()
        } catch (_: RuntimeException) {
        }
    }

    /** False when Android refuses, for example because the owner of the phone switched the clipboard off. */
    fun copy(text: String): Boolean = copy(text, CLEAR_AFTER)

    /** The 12 words, a key or backup codes of the account: those pages say 60 seconds. Here they also go when the person went on to another app. */
    fun copyForAccount(text: String) {
        copy(text, CLEAR_ACCOUNT_AFTER)
    }

    private fun copy(text: String, after: Long): Boolean {
        val clipboard = clipboard ?: return false
        val fresh = UUID.randomUUID().toString()
        val clip = ClipData.newPlainText(app.getString(R.string.common_tile), text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(SENSITIVE, true)
            putString(MARK, fresh)
        }
        mark = fresh
        try {
            clipboard.setPrimaryClip(clip)
        } catch (_: RuntimeException) {
            forget()
            return false
        }
        clearAt = SystemClock.elapsedRealtime() + after
        waits.value = true
        timer?.cancel()
        timer = scope.launch(Dispatchers.Main.immediate) {
            // In steps: the clock of a delay stands still while the phone sleeps, this one does not.
            while (true) {
                val left = clearAt - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(left.coerceAtMost(1_000))
            }
            clear()
        }
        return true
    }

    private fun clear() {
        val now = description()
        if (now == null || now.mark() == mark) {
            try {
                clipboard?.clearPrimaryClip()
            } catch (_: RuntimeException) {
            }
        }
        forget()
    }

    private fun forget() {
        timer?.cancel()
        timer = null
        mark = null
        waits.value = false
    }

    /** Null when the clipboard is empty or Android does not let us look. Reading only this shows no "pasted from your clipboard". */
    private fun description(): ClipDescription? = try {
        clipboard?.primaryClipDescription
    } catch (_: RuntimeException) {
        null
    }

    private fun ClipDescription.mark(): String? = extras?.getString(MARK)

    private companion object {
        const val CLEAR_AFTER = 30_000L
        const val CLEAR_ACCOUNT_AFTER = 60_000L
        const val MARK = "io.beebeeb.twofa.copy"
        /** `ClipDescription.EXTRA_IS_SENSITIVE`, which has a name since Android 13 and is read by keyboards before it. */
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}

/** Keeps the app running until [Copy] has emptied the clipboard, a minute at most. It does nothing else and holds no secret. */
class CopyService : Service() {
    private var follow: Job? = null
    private var newest = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        newest = startId
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION, notification(), type)
        } catch (_: RuntimeException) {
            // Android changed its mind. The clipboard is emptied when the person comes back.
            stopSelf(newest)
            return START_NOT_STICKY
        }
        val app = application as TwoFactorApp
        if (follow?.isActive != true) {
            follow = app.scope.launch(Dispatchers.Main.immediate) {
                app.copy.waiting.first { !it }
                // By number: when the next start is already on its way, the service stays for that one.
                stopSelf(newest)
            }
        }
        return START_NOT_STICKY
    }

    /** Three minutes are over. Cannot happen in a minute, but Android ends an app that ignores this. */
    override fun onTimeout(startId: Int) = stopSelf()

    override fun onDestroy() {
        follow?.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.common_clipboard_channel))
                .setShowBadge(false)
                .build(),
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.app_symbol)
            .setContentText(getString(R.string.common_clipboard_text))
            .setSilent(true)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .build()
    }

    companion object {
        private const val CHANNEL = "clipboard"
        private const val NOTIFICATION = 1

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, CopyService::class.java))
            } catch (_: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException: the app was already too long away.
            }
        }
    }
}
