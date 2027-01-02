package io.beebeeb.twofa.account

import android.app.Application
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import io.beebeeb.account.AccountClient
import io.beebeeb.account.AccountPage
import io.beebeeb.account.AccountRow
import io.beebeeb.account.AccountServer
import io.beebeeb.account.AccountStanding
import io.beebeeb.account.AccountState
import io.beebeeb.account.BeebeebAccount
import io.beebeeb.account.BeebeebAccountBanner
import io.beebeeb.account.BeebeebAccountPage
import io.beebeeb.account.BeebeebConfirm
import io.beebeeb.account.BeebeebFirstStart
import io.beebeeb.account.BeebeebLock
import io.beebeeb.account.BeebeebProduct
import io.beebeeb.account.BeebeebSplash
import io.beebeeb.account.FirstStart
import io.beebeeb.account.FirstStartResult
import io.beebeeb.account.LockResult
import io.beebeeb.account.LockSettings
import io.beebeeb.account.SignedOutNotice
import io.beebeeb.account.backend.AccountKitError
import io.beebeeb.account.backend.Codes
import io.beebeeb.twofa.BuildConfig
import io.beebeeb.twofa.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import uniffi.beebeeb_uniffi.AuthHttpRequest
import uniffi.beebeeb_uniffi.AuthHttpResponse
import uniffi.beebeeb_uniffi.MasterKeyHandle

/** Who is signed in. The app works the same for all of them; only sync needs somebody. */
sealed interface Who {
    data object Loading : Who
    /**
     * [byChoice]: nothing ended the session but the person, or there never was one. [accountGone]: the server says the account is deleted;
     * a date of a planned deletion that passed does not count, then the account still is there.
     */
    data class SignedOut(val byChoice: Boolean, val accountGone: Boolean = false) : Who
    data class SignedIn(val userId: String, val email: String, val name: String?) : Who
}

/** For one sync. [close] it when core has it; never keep it. */
class SyncSession(val userId: String, val masterKey: MasterKeyHandle) : AutoCloseable {
    override fun close() = masterKey.close()
}

/** The app lock. [afterMinutes] counts only when it is [on]; 0 is at once. */
data class LockInfo(val on: Boolean, val afterMinutes: Int)

/** How "is it you?" ended. [NoLock]: this phone has no screen lock to ask for, so the app asks a plain question itself. */
enum class Proved { Yes, No, NoLock }

/** The pages of the shared account package this app goes to by itself. */
enum class GatePage { Home, Password, AppLock, Plan, ApproveSignIn, DeleteAccount }

/** The server gave no answer. Codes work without it. */
class CannotReach : Exception("no answer")

/** Another account is signed in now, or nobody. */
class OtherAccount : Exception("another account")

/**
 * The door to the shared account package: signing in, the account's pages, the plan and the app lock. No other file of this app knows it.
 *
 * [onSignedIn] runs after every sign-in, before the screens of the app show. [onSignOut] runs before the person signs out here, while the
 * session still works, and has a few seconds; also when another device signed this phone out: then there is no session to sync with, and
 * nothing is asked afterwards. Not when the session ended by itself.
 */
class AccountGate(
    app: Application,
    scope: CoroutineScope,
    onSignedIn: suspend (userId: String) -> Unit,
    onSignOut: suspend () -> Unit,
) {
    private val account: AccountClient = BeebeebAccount.create(
        context = app,
        server = AccountServer(
            apiOrigin = BuildConfig.API_ORIGIN,
            // Never in the real app: both its addresses are https.
            allowLocalhost = listOf(BuildConfig.API_ORIGIN, BuildConfig.ACCOUNT_ORIGIN).any { it.startsWith("http://") },
            // Signing in is in the app: email and password, a passkey, or another device. The server has no page in the browser for it yet.
            accountOrigin = null,
        ),
        product = BeebeebProduct(
            id = PRODUCT,
            name = "2FA",
            icon = R.drawable.app_mark,
            version = BuildConfig.VERSION_NAME,
            welcomeText = app.getString(R.string.common_welcome),
            accountIsOptional = true,
            afterSignIn = { session ->
                val userId = session.userId
                session.masterKey.close()
                onSignedIn(userId)
            },
            beforeSignOut = onSignOut,
            // Nobody asked for this ending: the codes stay on this phone, whatever the reason is, and nothing is asked. Sync waits, and the
            // app says so above the codes. Also when the account was deleted, or when only the date of a planned deletion has passed.
            onSessionEnded = { },
            // No onDeviceRevoked: when this phone is signed out from another device its codes stay, as the page with the devices says. Without
            // them the person could be locked out of every service they are for. Sync waits, and the app says so above the codes.
        ),
    )

    val who: StateFlow<Who> = account.state.map(::personIn).stateIn(scope, SharingStarted.Eagerly, personIn(account.state.value))

    val lock: StateFlow<LockInfo> = account.lock.settings.map(::infoOf).stateIn(scope, SharingStarted.Eagerly, infoOf(account.lock.settings.value))

    /** The lock screen stands over the app. What only a present person may see waits until this is false. */
    val locked: StateFlow<Boolean> get() = account.lock.locked

    /** The account is frozen or about to be deleted. [Banner] says so, above the codes. */
    val hasNote: StateFlow<Boolean> =
        combine(account.state, account.standing) { state, standing -> state is AccountState.SignedIn && standing != AccountStanding() }
            .stateIn(scope, SharingStarted.Eagerly, false)

    private val opened = MutableStateFlow(0)

    /** True while a link about the account waits for the account's page, or for signing in, to show it. Says so again for every link. */
    val pageAsked: Flow<Boolean> = combine(account.pendingPage, opened) { page, _ -> page != null }

    /**
     * The codes on the account changed, may have changed while nobody listened, or this account may do more or less than before. Listens only
     * while this is collected; comes back by itself and never fails.
     */
    val recordsChanged: Flow<Unit> =
        account.signals().filter { it.type == RECORDS_CHANGED && it.product == PRODUCT || it.type == PRODUCTS_CHANGED }.map { }

    suspend fun session(): SyncSession? = account.session()?.let { SyncSession(it.userId, it.masterKey) }

    /**
     * Sends a request that core made, on the session of [userId] or not at all: it holds the codes of that account. Every status is an answer.
     */
    @Throws(CannotReach::class, OtherAccount::class)
    suspend fun send(request: AuthHttpRequest, userId: String): AuthHttpResponse {
        return try {
            account.send(request, userId)
        } catch (e: AccountKitError) {
            throw if (e.code == Codes.OTHER_ACCOUNT || e.code == Codes.SESSION_REFUSED) OtherAccount() else CannotReach()
        }
    }

    /** The server answered that the session ended. The package looks into it and signs out when it is true. */
    fun refused(answer: AuthHttpResponse?) = account.sessionRefused(answer)

    /** True when [intent] is a link about the account; [pageAsked] follows. */
    fun open(intent: Intent): Boolean = account.open(intent).also { if (it) opened.value++ }

    /** Asks for the fingerprint, the face or the screen lock, also when the app lock is off. [title] is what Android's sheet says. */
    suspend fun prove(activity: FragmentActivity, title: String): Proved = when (account.lock.confirm(activity, title)) {
        LockResult.Confirmed -> Proved.Yes
        LockResult.Unavailable -> Proved.NoLock
        LockResult.Cancelled, LockResult.Failed -> Proved.No
    }

    // The shared screens

    @Composable
    fun Splash() = BeebeebSplash(account.product)

    /** The lock screen over everything of the app, when it is time. */
    @Composable
    fun Lock(content: @Composable () -> Unit) = BeebeebLock(account, content = content)

    /** The very first screen: sign in, create an account, or use the app without one. Without an account a link that waited for one is forgotten. */
    @Composable
    fun Welcome(onDone: () -> Unit) = BeebeebFirstStart(
        account,
        onDone = { result ->
            result.wipe()
            // Before onDone: after it the app opens a link that still waits, and that would be a sign-in.
            if (result !is FirstStartResult.SignedIn) account.dropPendingLink()
            onDone()
        },
    )

    /** Signing in or creating an account, later on. Closed without signing in: a link that waited for it is forgotten. */
    @Composable
    fun SignIn(onClose: () -> Unit, onSignedIn: () -> Unit) {
        val close = {
            account.dropPendingLink()
            onClose()
        }
        // Back on the first page is ours. The pages after it take it themselves.
        BackHandler(onBack = close)
        BeebeebFirstStart(
            account,
            start = FirstStart.SignIn,
            onClose = close,
            onDone = { result ->
                result.wipe()
                if (result is FirstStartResult.SignedIn) onSignedIn() else close()
            },
        )
    }

    /** Nobody here needs the key that comes along. */
    private fun FirstStartResult.wipe() {
        if (this is FirstStartResult.SignedIn) session.masterKey.close()
    }

    @Composable
    fun Page(page: GatePage, onClose: () -> Unit) = BeebeebAccountPage(
        account,
        start = when (page) {
            GatePage.Home -> AccountPage.Home
            GatePage.Password -> AccountPage.Password
            GatePage.AppLock -> AccountPage.AppLock
            GatePage.Plan -> AccountPage.Plan
            GatePage.ApproveSignIn -> AccountPage.ApproveSignIn
            GatePage.DeleteAccount -> AccountPage.DeleteAccount
        },
        onClose = onClose,
    )

    /**
     * What is wrong with the account itself: frozen, or about to be deleted with the way to undo it. Signing in alone does not undo that. Draws
     * nothing otherwise.
     */
    @Composable
    fun Banner(onOpen: (GatePage) -> Unit) = BeebeebAccountBanner(account) { page ->
        onOpen(if (page == AccountPage.DeleteAccount) GatePage.DeleteAccount else GatePage.Home)
    }

    /** Avatar, name and email. */
    @Composable
    fun PersonRow(onClick: () -> Unit, modifier: Modifier = Modifier) = AccountRow(account, modifier, onClick = onClick)

    /**
     * The shared proof for what the server wants proved: the password of the account or a passkey. Draws itself over the screen. [onToken] gets
     * the single-use token for the one request that follows at once. [again]: the page is shown once more, because the first token was not
     * taken; see [BeebeebConfirm].
     */
    @Composable
    fun Confirm(title: String, onToken: (String) -> Unit, onCancel: () -> Unit, again: Boolean = false) =
        BeebeebConfirm(account, title = title, onConfirmed = onToken, onCancel = onCancel, again = again)

    private fun personIn(state: AccountState): Who = when (state) {
        AccountState.Loading -> Who.Loading
        is AccountState.SignedOut -> Who.SignedOut(
            byChoice = state.notice == null,
            accountGone = state.notice == SignedOutNotice.AccountDeleted,
        )
        is AccountState.SignedIn -> Who.SignedIn(state.profile.userId, state.profile.email, state.profile.name)
    }

    private fun infoOf(settings: LockSettings) = LockInfo(settings.on, settings.after.delay.inWholeMinutes.toInt())

    private companion object {
        const val PRODUCT = "twofa"
        const val RECORDS_CHANGED = "records.changed"
        const val PRODUCTS_CHANGED = "products.changed"
    }
}
