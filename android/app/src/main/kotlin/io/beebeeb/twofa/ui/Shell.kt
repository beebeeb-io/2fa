package io.beebeeb.twofa.ui

import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import io.beebeeb.kit.ABarAction
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.ANav
import io.beebeeb.kit.ANavItem
import io.beebeeb.kit.ASnackState
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.rememberSnackState
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.AccountGate
import io.beebeeb.twofa.account.Proved
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The messages of the whole app. Every screen hands it to its frame, `AScreen(snackbar = LocalMessages.current)`, so that "Code added" is
 * still there on the screen that comes after. Say something with `AppModel.say`.
 */
val LocalMessages = staticCompositionLocalOf<ASnackState> { error("No MessageHost around this") }

/** Around all screens, once. A new message takes the place of the one that is there. */
@Composable
fun MessageHost(app: AppModel, content: @Composable () -> Unit) {
    val snack = rememberSnackState()
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(app, snack) {
        app.messages.collectLatest { message ->
            val usual = if (message.action == null) 4_000L else 10_000L
            // As long as the bar itself takes: longer for who asked Android for more time. Android can say "for ever", so there is an end to it.
            val time = accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = usual,
                containsIcons = false,
                containsText = true,
                containsControls = message.action != null,
            ) ?: usual
            val end = SystemClock.elapsedRealtime() + time.coerceAtMost(120_000L)
            // The first page that goes takes the message with it, also when it stands on the page that comes. Then that page shows it again.
            var tapped = snack.show(message.text, message.action)
            while (!tapped) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 500) return@collectLatest
                // Only for the time that is left: the camera and the pages of the account have no place for it, and it must not turn up later.
                tapped = withTimeoutOrNull(left) { snack.show(message.text, message.action) } ?: return@collectLatest
            }
            message.onAction()
        }
    }
    CompositionLocalProvider(LocalMessages provides snack, content = content)
}

/** The floating bar of the two tabs: `AScreen(nav = { Tabs(nav, Route.Codes, onAdd = …) })`. [onAdd]: the yellow button beside it. */
@Composable
fun Tabs(nav: Nav, current: Route, onAdd: (() -> Unit)? = null) {
    val add = stringResource(R.string.common_add)
    ANav(
        items = listOf(
            ANavItem(AkIcon.Otp, stringResource(R.string.common_tab_codes), selected = current == Route.Codes) { nav.tab(Route.Codes) },
            ANavItem(AkIcon.Gear, stringResource(R.string.common_tab_settings), selected = current == Route.Settings) { nav.tab(Route.Settings) },
        ),
        add = onAdd?.let { ABarAction(AkIcon.Plus, add, onClick = it) },
    )
}

/** The activity, for Android's own questions. */
@Composable
fun rememberActivity(): FragmentActivity {
    val activity = LocalActivity.current
    return remember(activity) { activity as FragmentActivity }
}

/**
 * "Is it you?", before a setup key is shown, a backup is made, codes go for good. Android asks for the fingerprint, the face or the screen
 * lock. A phone without a screen lock gets a plain question.
 */
class Proof internal constructor(private val gate: AccountGate, private val activity: FragmentActivity, private val scope: CoroutineScope) {
    internal class Plain(val title: String, val text: String?, val action: String, val danger: Boolean, val onYes: () -> Unit)

    internal var plain by mutableStateOf<Plain?>(null)
    private var asking: Job? = null

    /**
     * [title] is what Android's sheet says, and the plain question; [plainText] and [plainAction] ("Continue" when null) belong to the plain
     * question only. Without [plainText] the plain question says that this phone has no screen lock. Nothing happens when the person says no.
     */
    fun ask(title: String, plainText: String? = null, plainAction: String? = null, danger: Boolean = false, onYes: () -> Unit) {
        if (asking?.isActive == true) return
        asking = scope.launch {
            when (gate.prove(activity, title)) {
                Proved.Yes -> onYes()
                Proved.NoLock -> plain = Plain(title, plainText, plainAction ?: activity.getString(R.string.common_continue), danger, onYes)
                Proved.No -> Unit
            }
        }
    }
}

/** `val proof = rememberProof(app)`, then `proof.ask("…") { … }` in a click. Draws the plain question by itself. */
@Composable
fun rememberProof(app: AppModel): Proof {
    val activity = rememberActivity()
    val scope = rememberCoroutineScope()
    val proof = remember(activity) { Proof(app.gate, activity, scope) }
    proof.plain?.let { question ->
        val close = { proof.plain = null }
        ADialog(
            title = question.title,
            onDismiss = close,
            text = question.text ?: stringResource(R.string.common_no_screen_lock),
            actions = listOf(
                ADialogAction(stringResource(R.string.common_cancel), onClick = close),
                ADialogAction(question.action, danger = question.danger) {
                    close()
                    question.onYes()
                },
            ),
        )
    }
    return proof
}
