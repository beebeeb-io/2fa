package io.beebeeb.twofa

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import kotlinx.serialization.Serializable

/**
 * One route per screen. Only ids travel here, because Android writes the routes to its saved state: what
 * is secret (a new code, an opened file, a password) goes from screen to screen in [Drafts].
 */
@Serializable
sealed interface Route {
    // The two tabs
    /** The list, with the menu of a code and the ways to add one as sheets. */
    @Serializable data object Codes : Route
    @Serializable data object Settings : Route

    /** Selecting codes and putting them in order. [first] is selected already when the person came here by holding a row. */
    @Serializable data class Arrange(val first: String? = null) : Route
    @Serializable data object Search : Route

    /** The camera. [forImport]: opened from the steps of Google Authenticator. */
    @Serializable data class Scanner(val forImport: Boolean = false) : Route
    /** Android's own picker for a picture. [many]: several pictures of one export. */
    @Serializable data class FromPicture(val many: Boolean = false) : Route
    /** The last look before a new code is saved. Needs [Drafts.newCode]. */
    @Serializable data object CheckCode : Route
    /** A setup key by hand. */
    @Serializable data object EnterKey : Route

    /** Which app the codes come from. */
    @Serializable data object ImportFrom : Route
    /** The steps in the other app. [source] is the name of an `OtpSource`. */
    @Serializable data class ImportHow(val source: String) : Route
    /** The password of a file. Needs [Drafts.file]. */
    @Serializable data object ImportPassword : Route
    /** What will be added. Needs [Drafts.import]. */
    @Serializable data object ImportOverview : Route
    /** What is left out, before and after the import. Needs [Drafts.import] or [Drafts.imported]. */
    @Serializable data object ImportSkipped : Route
    /** What was added. Needs [Drafts.imported]. */
    @Serializable data object ImportDone : Route
    /** Why a file can't be used. Needs [Drafts.failed]. */
    @Serializable data object ImportFailed : Route
    /** What another app shared is being read. Needs [Drafts.handed]. */
    @Serializable data object HandedIn : Route

    @Serializable data class Details(val id: String) : Route
    @Serializable data class EditCode(val id: String) : Route
    /** Go here only after `Proof` said yes. */
    @Serializable data class SetupKey(val id: String) : Route

    @Serializable data object Groups : Route
    /** Choosing the codes for a group. */
    @Serializable data class AddToGroup(val groupId: String) : Route

    @Serializable data object Backup : Route
    /** Go here only after `Proof` said yes. */
    @Serializable data object MakeBackup : Route
    @Serializable data object BackupSaved : Route
    /** Android's own picker for a backup file. */
    @Serializable data object Restore : Route

    @Serializable data object Sync : Route
    /** The codes were removed from the account on another device. */
    @Serializable data object EmptiedElsewhere : Route
    /** The codes on the account can't be opened with the key of this phone. */
    @Serializable data object MasterKeyChanged : Route

    /** After signing out: do the codes stay on this phone? */
    @Serializable data object Leaving : Route

    /** How codes are shown and copied. */
    @Serializable data object CodeSettings : Route
    @Serializable data object Trash : Route
    @Serializable data object About : Route
    @Serializable data object Licenses : Route
    @Serializable data object Help : Route
    /** One page of the help. [topic] is the name of a `HelpTopic`. */
    @Serializable data class HelpPage(val topic: String) : Route

    /** The shared pages of the account. [page] is the name of a `GatePage`. */
    @Serializable data class Account(val page: String) : Route
    /** The shared screens to sign in or to create an account. [forCodes]: to get the codes, or to have them on another phone too. */
    @Serializable data class SignIn(val forCodes: Boolean = false) : Route
}

/**
 * The ways out of one screen. They work only while that screen is the one on top, so a second tap, or an answer that comes after the person
 * went back, does nothing.
 */
class Nav internal constructor(private val entry: NavBackStackEntry, private val controller: NavHostController) {
    private val onTop: Boolean get() = controller.currentBackStackEntry?.id == entry.id

    /** Opens [route] over this screen. */
    fun go(route: Route) {
        if (onTop) controller.navigate(route) { launchSingleTop = true }
    }

    fun back() {
        if (onTop && controller.previousBackStackEntry != null) controller.popBackStack()
    }

    /** Opens [route] in the place of this screen: this step is finished, back does not return to it. */
    fun replace(route: Route) {
        if (onTop) controller.navigate(route) { popUpTo(entry.destination.id) { inclusive = true } }
    }

    /** To the list of codes. Everything in between is finished. */
    fun toCodes() {
        if (onTop) controller.popBackStack<Route.Codes>(inclusive = false)
    }

    /** The list of codes with [route] over it. Everything in between is finished. */
    fun fromCodes(route: Route) {
        if (onTop) controller.navigate(route) { popUpTo<Route.Codes> { inclusive = false } }
    }

    /** One of the two tabs. Each keeps its place. */
    fun tab(route: Route) {
        if (!onTop) return
        // A page over the list is closed first, or it would come back with the tab.
        if (!entry.destination.hasRoute<Route.Settings>()) controller.popBackStack<Route.Codes>(inclusive = false)
        controller.navigate(route) {
            popUpTo<Route.Codes> { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}
