package io.beebeeb.twofa.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.Who
import kotlinx.coroutines.launch

/** What the app asks by itself after signing in and after signing out. Once, beside the screens. */
@Composable
fun AccountQuestions(app: AppModel, controller: NavHostController) {
    val who by app.gate.who.collectAsStateWithLifecycle()
    val phone by app.phone.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    val locked by app.gate.locked.collectAsStateWithLifecycle()
    val syncThese by Questions.syncThese.collectAsStateWithLifecycle()
    val answered by Questions.leavingAnswered.collectAsStateWithLifecycle()
    val entry by controller.currentBackStackEntryAsState()
    val place = entry?.destination

    // The pages of the account close themselves first.
    val onTab = place != null && (place.hasRoute<Route.Codes>() || place.hasRoute<Route.Settings>())
    val leaving = (who as? Who.SignedOut)?.byChoice == true && phone?.leaving != null && !answered && view != null && onTab && !locked && !app.codeOver
    LaunchedEffect(controller, leaving) {
        if (leaving) {
            controller.navigate(Route.Leaving) {
                popUpTo<Route.Codes> { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    val busyWithAccount = app.codeOver || place == null || place.hasRoute<Route.SignIn>() || place.hasRoute<Route.Account>()
    val openSync by Questions.openSync.collectAsStateWithLifecycle()
    val toSync = openSync && who is Who.SignedIn && !busyWithAccount && !locked
    LaunchedEffect(controller, toSync) {
        if (toSync) {
            Questions.openSync.value = false
            controller.navigate(Route.Sync) { launchSingleTop = true }
        }
    }

    val empty = view?.snapshot?.let { it.items.isEmpty() && it.trash.isEmpty() } == true
    if ((syncThese ?: (phone?.askSync == true)) && who is Who.SignedIn && view?.sync?.on == false && !busyWithAccount && !locked) {
        val close: () -> Unit = {
            Questions.syncThese.value = false
            app.viewModelScope.launch { app.settings.setAskSync(false) }
        }
        ADialog(
            title = stringResource(R.string.settings_sync_ask_title),
            onDismiss = close,
            text = stringResource(if (empty) R.string.settings_sync_ask_text_empty else R.string.settings_sync_ask_text),
            actions = listOf(
                ADialogAction(stringResource(R.string.settings_not_now), onClick = close),
                ADialogAction(stringResource(R.string.settings_sync)) {
                    close()
                    app.viewModelScope.launch { if (!app.sync.turnOn()) app.sayFailed() }
                },
            ),
        )
    }
}
