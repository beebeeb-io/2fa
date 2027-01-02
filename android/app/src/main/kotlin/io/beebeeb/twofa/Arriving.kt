package io.beebeeb.twofa

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.twofa.vault.VaultState

/**
 * Something from outside takes the place of what is open: an export link, or what another app shared. A link goes first. Nothing moves
 * while an import is written, while a code is checked over an account page, at an account page or a sign-in, or on a page that stays open.
 * When a new code, a form, a choice or the outcome of an import is open, the person is asked first.
 */
@Composable
internal fun Arriving(app: AppModel, controller: NavHostController) {
    val here by controller.currentBackStackEntryAsState()
    val place = here?.destination ?: return
    val found = app.exportLink
    // What was shared waits for an open vault.
    val vault by app.vaultState.collectAsStateWithLifecycle()
    val handed = app.handed.takeIf { vault is VaultState.Open }
    if (found == null && handed == null) return
    // What is being read there becomes a page of its own in a moment. A link then asks about that page, and does not mix with it.
    if (found != null && place.hasRoute<Route.HandedIn>()) return
    if (app.importing || app.codeOver || place.isAccount() || place.hasRoute<Route.EmptiedElsewhere>() || place.hasRoute<Route.Leaving>()) return
    val newCode = controller.holds<Route.CheckCode>()
    val other = controller.holds<Route.EnterKey>() || controller.holds<Route.EditCode>() || controller.holds<Route.ImportPassword>() ||
        controller.holds<Route.ImportOverview>() || controller.holds<Route.ImportDone>() || controller.holds<Route.MakeBackup>() ||
        controller.holds<Route.AddToGroup>() ||
        // An export of several QR codes that is not whole yet: what was shared would start again without it.
        found == null && app.drafts.parts != null && controller.holds<Route.Scanner>()

    val openLink = {
        val link = found
        if (link != null) {
            app.exportLink = null
            if (newCode || other) controller.popBackStack<Route.Codes>(inclusive = false)
            // One part of an export: the scanner collects the rest, and says how many are in when it is open already.
            val route = app.routeFor(link) ?: Route.Scanner(forImport = true)
            if (route !is Route.Scanner || controller.currentDestination?.hasRoute<Route.Scanner>() != true) controller.navigate(route) { launchSingleTop = true }
        }
    }
    val openHanded = {
        if (handed != null) {
            // The screen reads only what it is given here, and nothing of what was open stays under it.
            app.drafts.clear()
            app.drafts.handed = handed
            app.handed = null
            if (handed.left > 0) app.say(Message(app.counted(R.plurals.import_shared_left, handed.left)))
            controller.navigate(Route.HandedIn) { popUpTo<Route.Codes> { inclusive = false } }
        }
    }

    if (!newCode && !other) {
        LaunchedEffect(found, handed) { if (found != null) openLink() else openHanded() }
        return
    }
    // What came in is dropped, and what was open stays as it is.
    val keep = {
        if (found != null) {
            app.exportLink = null
            if (!controller.holds<Route.Scanner>()) {
                app.drafts.scan = null
                app.drafts.parts = null
            }
        } else {
            app.handed = null
        }
    }
    val open = { if (found != null) openLink() else openHanded() }
    ADialog(
        title = stringResource(if (newCode) R.string.add_unsaved_title else R.string.common_link_close_title),
        text = stringResource(if (newCode) R.string.add_unsaved_text else R.string.common_link_close_text),
        onDismiss = keep,
        actions = listOf(
            ADialogAction(stringResource(R.string.common_cancel), onClick = keep),
            ADialogAction(stringResource(if (newCode) R.string.add_unsaved_drop else R.string.add_close), danger = true, onClick = open),
        ),
    )
}

internal fun NavDestination?.isAccount(): Boolean =
    this != null && (hasRoute<Route.Account>() || hasRoute<Route.SignIn>())

internal inline fun <reified T : Route> NavHostController.holds(): Boolean = try {
    getBackStackEntry<T>()
    true
} catch (_: IllegalArgumentException) {
    false
}
