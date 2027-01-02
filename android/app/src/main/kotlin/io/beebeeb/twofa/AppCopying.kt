package io.beebeeb.twofa

import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import io.beebeeb.twofa.ui.Copy
import io.beebeeb.twofa.vault.LAST_SECONDS
import io.beebeeb.twofa.vault.LiveCode
import io.beebeeb.twofa.vault.VaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpKind

/** What a tap, the refresh icon of a counter code and the copy of a new code end in: the clipboard and the marks on the rows. */
internal class Copying(private val app: AppModel, private val clipboard: Copy) {
    val rowMarks = MutableStateFlow(Marks())
    private val tapping = Mutex()
    private var copiedTimer: Job? = null

    /**
     * A tap on a row: copies the code and shows it when codes are hidden. For a counter code it makes a new one, unless one stands there:
     * [onScreen] is the one that was drawn under the finger, and that is the one that is copied.
     */
    fun tap(item: OtpItem, onScreen: CounterShown? = null, done: (Boolean) -> Unit = {}) =
        copy(item, newCounterCode = false, onScreen, done)

    /** The refresh icon of a counter code. */
    fun newCounterCode(item: OtpItem) = copy(item, newCounterCode = true)

    /**
     * The code that was just saved over an account page or a sign-in is copied for the page under it. No message of ours: that would wait and
     * turn up on the list later. A counter code is not copied and not used up. [asked]: the person tapped "Copy code" for a code that was here
     * already. Then a counter code is made and copied too, and what goes wrong is said.
     */
    fun copyNew(id: String, asked: Boolean = false) {
        val item = (app.vault.state.value as? VaultState.Open)?.view?.snapshot?.items?.find { it.id == id }
        if (item == null) {
            if (asked) toast(R.string.common_code_gone)
            return
        }
        val counter = item.options.kind is OtpKind.Hotp
        if (counter && !asked) return
        app.parts.scope.launch(Dispatchers.Main.immediate) {
            tapping.withLock {
                val why = app.trouble {
                    if (counter) return@trouble copyCounterCode(id, fresh = false, onScreen = null, tell = ::toast)
                    val now = System.currentTimeMillis()
                    val live = LiveCode(app.vault.read { it.codeAt(id, now) })
                    val left = live.secondsLeft(now)
                    val next = live.code.next?.takeIf { left <= LAST_SECONDS && app.phone.value?.copyNext == true }
                    if (clipboard.copy(next ?: live.code.code)) {
                        val period = live.code.validUntilMs - live.code.validFromMs
                        val until = live.code.validUntilMs + if (next == null) 0L else period
                        show(id, until, now)
                        copied(id)
                        toast(R.string.common_copied_short)
                    } else if (asked) {
                        toast(R.string.common_failed)
                    }
                }
                if (asked && why != null) toast(why)
            }
        }
    }

    /** Over an account page, where our own message has no place. */
    private fun toast(@StringRes text: Int) {
        val isCopied = text == R.string.common_copied_short
        // From Android 13 on the system says by itself that something was copied.
        if (isCopied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        Toast.makeText(app.parts, text, if (isCopied) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
    }

    private fun copy(item: OtpItem, newCounterCode: Boolean, onScreen: CounterShown? = null, done: (Boolean) -> Unit = {}) {
        // The app's own scope: the window of a widget can close while the code is still on its way to the clipboard.
        app.parts.scope.launch(Dispatchers.Main.immediate) {
            // One after the other: two quick taps on a counter code must not use up two numbers.
            tapping.withLock {
                var ok = true
                val why = app.trouble {
                    if (item.options.kind is OtpKind.Hotp) {
                        copyCounterCode(item.id, newCounterCode, onScreen)
                    } else {
                        ok = copyTimeCode(item.id)
                    }
                }
                if (why != null) app.say(why)
                done(ok && why == null)
            }
        }
    }

    private suspend fun copyTimeCode(id: String): Boolean {
        val now = System.currentTimeMillis()
        // A code that stands on the phone and is valid now goes to the clipboard at once, without the vault.
        val live = app.codes.now(id)?.takeIf { now in it.code.validFromMs until it.code.validUntilMs }
            ?: LiveCode(app.vault.read { it.codeAt(id, now) })
        val left = live.secondsLeft(now)
        val next = live.code.next?.takeIf { left <= LAST_SECONDS && app.phone.value?.copyNext == true }
        if (!clipboard.copy(next ?: live.code.code)) {
            app.sayFailed()
            return false
        }
        val period = live.code.validUntilMs - live.code.validFromMs
        val until = live.code.validUntilMs + if (next == null) 0L else period
        show(id, until, now)
        copied(id)
        app.say(Message(if (next == null) app.words(R.string.common_copied) else app.counted(R.plurals.common_copied_next, left)))
        return true
    }

    private suspend fun copyCounterCode(id: String, fresh: Boolean, onScreen: CounterShown?, tell: (Int) -> Unit = { app.say(it) }) {
        val now = System.currentTimeMillis()
        // Until the choices of this phone are known the codes are hidden.
        val hide = app.phone.value?.hideCodes != false
        val known = rowMarks.value.counters[id]?.takeIf { !fresh && (it === onScreen || it.standsAt(now, hide)) }
        val shown = known ?: app.vault.change { open ->
            val kind = open.snapshot().items.find { it.id == id }?.options?.kind as? OtpKind.Hotp
            val made = open.nextCounterCode(id)
            CounterShown(made.code, used = kind?.counter ?: 0uL, madeAtMs = now)
        }
        rowMarks.update { it.copy(counters = it.counters + (id to shown)) }
        if (!clipboard.copy(shown.code)) return tell(R.string.common_failed)
        copied(id)
        tell(R.string.common_copied_short)
    }

    /** A setup key that is shown: the same rules as a code. */
    fun copySetupKey(key: String) {
        // Shown in groups of four; the other app wants it in one piece.
        if (clipboard.copy(key.filterNot { it.isWhitespace() })) app.say(R.string.common_copied) else app.sayFailed()
    }

    /**
     * With hidden codes [id] may be read until [until]. The mark also goes once that much time went by: when somebody sets the clock back the
     * code is hidden again.
     */
    private fun show(id: String, until: Long, now: Long) {
        rowMarks.update { it.copy(shown = it.shown.filterValues { end -> end > now } + (id to until)) }
        app.parts.scope.launch(Dispatchers.Main.immediate) {
            delay(until - now)
            rowMarks.update { if (it.shown[id] == until) it.copy(shown = it.shown - id) else it }
        }
    }

    private fun copied(id: String) {
        rowMarks.update { it.copy(copied = id) }
        copiedTimer?.cancel()
        copiedTimer = app.parts.scope.launch(Dispatchers.Main.immediate) {
            launch { app.settings.rememberCopied(id) }
            delay(COPIED_SHOWN)
            rowMarks.update { it.copy(copied = null) }
        }
    }

    private companion object {
        const val COPIED_SHOWN = 2_000L
    }
}
