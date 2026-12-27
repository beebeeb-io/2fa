package io.beebeeb.twofa

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AOver
import io.beebeeb.kit.Ak
import io.beebeeb.twofa.account.GatePage
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.CantOpen
import io.beebeeb.twofa.add.CheckCodeScreen
import io.beebeeb.twofa.add.EnterKeyScreen
import io.beebeeb.twofa.add.FromPictureScreen
import io.beebeeb.twofa.add.ScannerScreen
import io.beebeeb.twofa.backup.BackupSavedScreen
import io.beebeeb.twofa.backup.BackupScreen
import io.beebeeb.twofa.backup.MakeBackupScreen
import io.beebeeb.twofa.backup.RestoreScreen
import io.beebeeb.twofa.codes.ArrangeScreen
import io.beebeeb.twofa.codes.CodesScreen
import io.beebeeb.twofa.codes.SearchScreen
import io.beebeeb.twofa.detail.DetailsScreen
import io.beebeeb.twofa.detail.EditCodeScreen
import io.beebeeb.twofa.detail.SetupKeyScreen
import io.beebeeb.twofa.groups.AddToGroupScreen
import io.beebeeb.twofa.groups.GroupsScreen
import io.beebeeb.twofa.importing.ImportDoneScreen
import io.beebeeb.twofa.importing.ImportFailedScreen
import io.beebeeb.twofa.importing.ImportFromScreen
import io.beebeeb.twofa.importing.ImportHowScreen
import io.beebeeb.twofa.importing.ImportOverviewScreen
import io.beebeeb.twofa.importing.ImportPasswordScreen
import io.beebeeb.twofa.importing.ImportSkippedScreen
import io.beebeeb.twofa.settings.AboutScreen
import io.beebeeb.twofa.settings.CodeSettingsScreen
import io.beebeeb.twofa.settings.HelpPageScreen
import io.beebeeb.twofa.settings.HelpScreen
import io.beebeeb.twofa.settings.HelpTopic
import io.beebeeb.twofa.settings.LicensesScreen
import io.beebeeb.twofa.settings.SettingsScreen
import io.beebeeb.twofa.settings.TrashScreen
import io.beebeeb.twofa.sync.AccountQuestions
import io.beebeeb.twofa.sync.EmptiedElsewhereScreen
import io.beebeeb.twofa.sync.MasterKeyChangedScreen
import io.beebeeb.twofa.sync.SignInIsFor
import io.beebeeb.twofa.sync.SignOutQuestion
import io.beebeeb.twofa.sync.SyncScreen
import io.beebeeb.twofa.ui.MessageHost
import io.beebeeb.twofa.vault.VaultState
import uniffi.beebeeb_uniffi.OtpSource

/** What the app shows: a moment of nothing, the first start, or the pages. After the first start the codes never wait for the account. */
@Composable
fun Pages(app: AppModel) {
    val started by app.started.collectAsStateWithLifecycle()
    val who by app.gate.who.collectAsStateWithLifecycle()
    val vault by app.vaultState.collectAsStateWithLifecycle()
    when {
        started == null -> app.gate.Splash()
        started == true || app.skipsWelcome || (vault as? VaultState.Closed)?.why == CantOpen.Trouble -> MessageHost(app) { MainPages(app) }
        vault == VaultState.Opening || who == Who.Loading -> app.gate.Splash()
        isEmpty(vault) -> {
            LaunchedEffect(Unit) { app.welcomeWasShown = true }
            app.gate.Welcome(onDone = app::firstStartDone)
        }
        else -> {
            // Codes from before, or a vault that does not open: somebody was here already.
            LaunchedEffect(Unit) { app.firstStartDone() }
            app.gate.Splash()
        }
    }
}

private fun isEmpty(vault: VaultState): Boolean = vault is VaultState.Open && vault.view.snapshot.run { items.isEmpty() && trash.isEmpty() }

@Composable
private fun MainPages(app: AppModel) {
    val controller = rememberNavController()

    NavHost(
        navController = controller,
        startDestination = Route.Codes,
        modifier = Modifier.fillMaxSize().background(Ak.colors.surface),
        enterTransition = { if (betweenTabs()) fadeIn(tween(TAB)) else fadeIn(tween(MOVE)) + slideInHorizontally(tween(MOVE)) { it / PART } },
        exitTransition = { if (betweenTabs()) fadeOut(tween(TAB)) else fadeOut(tween(MOVE)) + slideOutHorizontally(tween(MOVE)) { -it / PART } },
        popEnterTransition = { if (betweenTabs()) fadeIn(tween(TAB)) else fadeIn(tween(MOVE)) + slideInHorizontally(tween(MOVE)) { -it / PART } },
        popExitTransition = { if (betweenTabs()) fadeOut(tween(TAB)) else fadeOut(tween(MOVE)) + slideOutHorizontally(tween(MOVE)) { it / PART } },
    ) {
        page<Route.Codes>(controller) { nav, _ -> CodesScreen(app, nav) }
        page<Route.Arrange>(controller) { nav, route -> ArrangeScreen(app, nav, first = route.first) }
        page<Route.Search>(controller) { nav, _ -> SearchScreen(app, nav) }

        page<Route.Scanner>(controller) { nav, route -> ScannerScreen(app, nav, forImport = route.forImport) }
        page<Route.FromPicture>(controller) { nav, route -> FromPictureScreen(app, nav, many = route.many) }
        page<Route.CheckCode>(controller) { nav, _ -> CheckCodeScreen(app, nav, onClose = nav::back) }
        page<Route.EnterKey>(controller) { nav, _ -> EnterKeyScreen(app, nav) }

        page<Route.ImportFrom>(controller) { nav, _ -> ImportFromScreen(app, nav) }
        page<Route.ImportHow>(controller) { nav, route -> ImportHowScreen(app, nav, source = OtpSource.valueOf(route.source)) }
        page<Route.ImportPassword>(controller) { nav, _ -> ImportPasswordScreen(app, nav) }
        page<Route.ImportOverview>(controller) { nav, _ -> ImportOverviewScreen(app, nav) }
        page<Route.ImportSkipped>(controller) { nav, _ -> ImportSkippedScreen(app, nav) }
        page<Route.ImportDone>(controller) { nav, _ -> ImportDoneScreen(app, nav) }
        page<Route.ImportFailed>(controller) { nav, _ -> ImportFailedScreen(app, nav) }

        page<Route.Details>(controller) { nav, route -> DetailsScreen(app, nav, id = route.id) }
        page<Route.EditCode>(controller) { nav, route -> EditCodeScreen(app, nav, id = route.id) }
        page<Route.SetupKey>(controller) { nav, route -> SetupKeyScreen(app, nav, id = route.id) }

        page<Route.Groups>(controller) { nav, _ -> GroupsScreen(app, nav) }
        page<Route.AddToGroup>(controller) { nav, route -> AddToGroupScreen(app, nav, groupId = route.groupId) }

        page<Route.Backup>(controller) { nav, _ -> BackupScreen(app, nav) }
        page<Route.MakeBackup>(controller) { nav, _ -> MakeBackupScreen(app, nav) }
        page<Route.BackupSaved>(controller) { nav, _ -> BackupSavedScreen(app, nav) }
        page<Route.Restore>(controller) { nav, _ -> RestoreScreen(app, nav) }

        page<Route.Sync>(controller) { nav, _ -> SyncScreen(app, nav) }
        page<Route.EmptiedElsewhere>(controller) { nav, _ -> EmptiedElsewhereScreen(app, nav) }
        page<Route.MasterKeyChanged>(controller) { nav, _ -> MasterKeyChangedScreen(app, nav) }
        page<Route.Leaving>(controller) { nav, _ -> SignOutQuestion(app, nav) }

        page<Route.Settings>(controller) { nav, _ -> SettingsScreen(app, nav) }
        page<Route.CodeSettings>(controller) { nav, _ -> CodeSettingsScreen(app, nav) }
        page<Route.Trash>(controller) { nav, _ -> TrashScreen(app, nav) }
        page<Route.About>(controller) { nav, _ -> AboutScreen(app, nav) }
        page<Route.Licenses>(controller) { nav, _ -> LicensesScreen(app, nav) }
        page<Route.Help>(controller) { nav, _ -> HelpScreen(app, nav) }
        page<Route.HelpPage>(controller) { nav, route -> HelpPageScreen(app, nav, topic = HelpTopic.valueOf(route.topic)) }

        page<Route.Account>(controller) { nav, route -> app.gate.Page(GatePage.valueOf(route.page), onClose = nav::back) }
        page<Route.SignIn>(controller) { nav, route ->
            SignInIsFor(codes = route.forCodes)
            app.gate.SignIn(onClose = nav::back, onSignedIn = nav::back)
        }
    }

    // After the NavHost: it has set the graph by now.
    CodeOverAccount(app)
    ExportFromLink(app, controller)
    val locked by app.gate.locked.collectAsStateWithLifecycle()
    LaunchedEffect(controller, locked) {
        // Behind the lock nothing moves: a link waits for the person.
        if (!locked) app.routes.collect { route ->
            // An account page or a sign-in on the screen takes its own links, and stays under a code that is checked.
            val overAccount = controller.currentDestination.isAccount()
            when {
                route == Route.CheckCode && (overAccount || app.codeOver) -> app.codeOver = true
                (route is Route.Account || route is Route.SignIn) && overAccount -> Unit
                else -> controller.navigate(route) { launchSingleTop = true }
            }
        }
    }
    val banner by app.banner.collectAsStateWithLifecycle()
    val here by controller.currentBackStackEntryAsState()
    LaunchedEffect(controller, banner, here?.id, app.codeOver) {
        // Never over an account page: that starts again when something lies over it. It is asked when that page is closed.
        if (app.banner.value != CodesBanner.EmptiedElsewhere || app.phone.value?.leaving != null || app.codeOver || controller.currentDestination.isAccount()) return@LaunchedEffect
        if (!controller.holds<Route.EmptiedElsewhere>()) controller.navigate(Route.EmptiedElsewhere) { launchSingleTop = true }
    }
    AccountQuestions(app, controller)
}

/** A new code checked over an account page or a sign-in: that page stays as it is underneath. */
@Composable
private fun CodeOverAccount(app: AppModel) {
    if (!app.codeOver) return
    val form = viewModel { OverForm() }
    CompositionLocalProvider(LocalViewModelStoreOwner provides form) {
        // Back is the check screen's own: its BackHandler comes after that of the window.
        AOver(onClose = {}) {
            CheckCodeScreen(app, nav = null) {
                app.codeOver = false
                form.viewModelStore.clear()
            }
        }
    }
}

/** An export link takes the place of what is open. When a new code or a form is open, the person is asked first. */
@Composable
private fun ExportFromLink(app: AppModel, controller: NavHostController) {
    val here by controller.currentBackStackEntryAsState()
    val found = app.exportLink ?: return
    val place = here?.destination ?: return
    if (app.codeOver || place.isAccount() || place.hasRoute<Route.EmptiedElsewhere>() || place.hasRoute<Route.Leaving>()) return
    val newCode = controller.holds<Route.CheckCode>()
    val other = controller.holds<Route.EnterKey>() || controller.holds<Route.EditCode>() || controller.holds<Route.ImportPassword>() ||
        controller.holds<Route.ImportOverview>() || controller.holds<Route.MakeBackup>()
    val open = {
        app.exportLink = null
        if (newCode || other) controller.popBackStack<Route.Codes>(inclusive = false)
        // One part of an export: the scanner collects the rest, and says how many are in when it is open already.
        val route = app.routeFor(found) ?: Route.Scanner(forImport = true)
        if (route !is Route.Scanner || controller.currentDestination?.hasRoute<Route.Scanner>() != true) controller.navigate(route) { launchSingleTop = true }
    }
    if (!newCode && !other) {
        LaunchedEffect(found) { open() }
        return
    }
    val keep = {
        app.exportLink = null
        if (!controller.holds<Route.Scanner>()) {
            app.drafts.scan = null
            app.drafts.parts = null
        }
    }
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

private fun NavDestination?.isAccount(): Boolean =
    this != null && (hasRoute<Route.Account>() || hasRoute<Route.SignIn>())

private inline fun <reified T : Route> NavHostController.holds(): Boolean = try {
    getBackStackEntry<T>()
    true
} catch (_: IllegalArgumentException) {
    false
}

private class OverForm : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    override fun onCleared() = viewModelStore.clear()
}

/** One screen, with its own way out. */
private inline fun <reified T : Route> NavGraphBuilder.page(controller: NavHostController, crossinline screen: @Composable (Nav, T) -> Unit) {
    composable<T> { entry ->
        val nav = remember(entry) { Nav(entry, controller) }
        val route = remember(entry) { entry.toRoute<T>() }
        screen(nav, route)
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean = initialState.isTab() && targetState.isTab()

private fun NavBackStackEntry.isTab(): Boolean = destination.hasRoute<Route.Codes>() || destination.hasRoute<Route.Settings>()

private const val MOVE = 220
private const val TAB = 120
private const val PART = 10
