package io.beebeeb.twofa

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.LiveCodes
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import io.beebeeb.twofa.vault.VaultView
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.beebeeb_uniffi.OtpDetails
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpImportRow
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpNewCode
import uniffi.beebeeb_uniffi.OtpNotACode
import uniffi.beebeeb_uniffi.OtpScan
import uniffi.beebeeb_uniffi.OtpScanResult
import uniffi.beebeeb_uniffi.OtpSource
import uniffi.beebeeb_uniffi.OtpVault

/** Everything the screens know and do. One for the activity, so that it survives turning the phone. Used on the main thread. */
class AppModel(application: Application) : AndroidViewModel(application) {
    internal val parts = application as TwoFactorApp
    val vault = parts.vault
    val gate = parts.gate
    val sync = parts.sync
    val pass = parts.pass
    val settings = parts.settings

    val drafts = Drafts()

    /** A new code is being checked over an account page or a sign-in, which stays as it is. */
    var codeOver by mutableStateOf(false)

    /** What an export link gave. It may take the place of what is open, so Pages asks first. */
    var exportLink by mutableStateOf<OtpScanResult?>(null)

    /** The widget's "Add a code" was tapped: the add sheet opens once the list is on screen. */
    var openAdd by mutableStateOf(false)

    /** What another app shared and is not on the screen yet. It may take the place of what is open, so Arriving asks first. */
    var handed by mutableStateOf<HandedOver?>(null)

    /** An import is being written. Nothing takes its page away until it is in. */
    var importing by mutableStateOf(false)

    /** The first start is done now, even when the phone has no room to write it down. */
    private val startedNow = MutableStateFlow(false)

    /** The first start is over. Known at once, also on a phone that has no room to write it down. Null until the choices of this phone are read. */
    val started: StateFlow<Boolean?> = combine(settings.values, startedNow) { phone, now -> phone?.let { it.firstStartDone || now } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The welcome page has been on the screen at least once. A link before that came with the start. */
    var welcomeWasShown = false

    /** The app was started by a link before the welcome page was shown. When nothing is saved the welcome comes at the next start. */
    var skipsWelcome by mutableStateOf(false)
        private set

    /**
     * The code of that link is saved, or not wanted. Without a saved code the welcome comes at the next start, not now: it would take the place
     * of what is open under the code, a sign-in for example.
     */
    fun linkIsDone() {
        if (!skipsWelcome) return
        val now = (vault.state.value as? VaultState.Open)?.view?.snapshot ?: return
        if (now.items.isNotEmpty() || now.trash.isNotEmpty()) firstStartDone()
    }

    /** The choices of this phone. Null for a moment at the start. */
    val phone: StateFlow<PhoneValues?> = settings.values

    /** The vault itself: opening, open or not to be opened. */
    val vaultState: StateFlow<VaultState> = vault.state

    /** The one set of codes for the whole app. */
    val codes = LiveCodes()

    /** Everything in the open vault. Null while it is not open. Its codes are put before anyone sees the new view. */
    val view: StateFlow<VaultView?> = vault.state.map { (it as? VaultState.Open)?.view }
        .onEach { view -> if (view == null) codes.clear() else codes.put(view.codes) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, (vault.state.value as? VaultState.Open)?.view)
        .also { flow -> flow.value?.let { codes.put(it.codes) } }

    /** The codes in the order that is chosen in the settings. Null while the vault is not open. Made off the main thread; only the order and whether codes of Pass are shown are followed. */
    val list: StateFlow<CodeList?> = combine(
        view,
        settings.values.map { it?.let { p -> p.order to p.fromPass } }.distinctUntilChanged(),
        gate.who,
    ) { view, choices, who ->
        if (view == null || choices == null) null
        else inOrder(view, choices.first, if (choices.second) fromPass(view, who) else emptyList())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val copying = Copying(this, parts.copy)
    val marks: StateFlow<Marks> = copying.rowMarks.asStateFlow()

    private val files = Files(this)
    private val keyChangedLater = MutableStateFlow(false)
    val banner: StateFlow<CodesBanner?> = combine(view, settings.values, gate.who, keyChangedLater, ::bannerFor)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val secondCopyAsked = MutableStateFlow(false)

    /** The first code was just saved and there is no second copy. The list shows the sheet about that and calls [secondCopyDone]. */
    val secondCopy: StateFlow<Boolean> = secondCopyAsked.asStateFlow()

    private val said = Channel<Message>(Channel.CONFLATED)
    /** For `MessageHost` only. */
    val messages: Flow<Message> = said.receiveAsFlow()

    private val asked = Channel<Route>(Channel.CONFLATED)
    /** Where something outside the screens wants to go: a link, a shared page. For `Pages` only. */
    val routes: Flow<Route> = asked.receiveAsFlow()

    init {
        viewModelScope.launch {
            vault.state.filterIsInstance<VaultState.Open>().first()
            // Android keeps the app for days: what is in the Trash for longer than 30 days goes each time the app comes to the front.
            // The banner about the backup file looks at the time again too.
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                trouble { if (vault.read { it.cleanTrash() } > 0u) vault.touched() else vault.reload() }
            }
        }
        viewModelScope.launch {
            view.collect { now -> if (now != null) settings.keepOnly((now.snapshot.items + now.snapshot.fromPass).mapTo(mutableSetOf()) { it.id }) }
        }
        viewModelScope.launch {
            // The first start shows the page of a link itself.
            gate.pageAsked.collectLatest { waits ->
                if (!waits) return@collectLatest
                // Where the welcome is skipped the pages are there already, and nobody else shows the link.
                combine(started, snapshotFlow { skipsWelcome }) { done, skips -> done == true || skips }.first { it }
                // Most pages need somebody who is signed in, so they come after that.
                if (gate.who.first { it != Who.Loading } !is Who.SignedIn) asked.send(Route.SignIn())
                gate.who.first { it is Who.SignedIn }
                asked.send(Route.Account(GATE_HOME))
            }
        }
    }

    private var taking: Job? = null

    /** Only the window with the pages takes links. A page of a widget has a model of its own and no place to show one. */
    fun takeLinks() {
        if (taking == null) taking = viewModelScope.launch { parts.links.receiveAsFlow().collect { openLink(it) } }
    }

    // Messages

    fun say(@StringRes text: Int, vararg values: Any): Unit = say(Message(words(text, *values)))

    fun say(message: Message) {
        said.trySend(message)
    }

    /** Why something did not work, in words. "Try again" is only said when it can help. [gone]: what it was about, when that is not here any more. */
    @StringRes
    fun wordsOf(why: OtpException?, @StringRes gone: Int = R.string.common_code_gone): Int = when (why) {
        // A code or a group that a newer version saved refuses every change.
        is OtpException.NewerVersion -> R.string.common_newer
        is OtpException.NotFound -> gone
        is OtpException.Storage -> R.string.detail_not_saved
        is OtpException.TooMany -> R.string.add_not_saved_many
        else -> R.string.common_failed
    }

    fun sayFailed(why: OtpException? = null, @StringRes gone: Int = R.string.common_code_gone): Unit = say(wordsOf(why, gone))
    internal fun words(@StringRes text: Int, vararg values: Any): String = parts.getString(text, *values)
    internal fun counted(@PluralsRes text: Int, count: Int): String = parts.resources.getQuantityString(text, count, count)
    // Changing

    /** A choice of this phone. When it can't be written down the old one stays, and the message says why. */
    fun choose(change: suspend PhoneSettings.() -> Boolean) {
        viewModelScope.launch { if (!settings.change()) say(R.string.detail_not_saved) }
    }

    /** Something the person changes, with nothing to wait for. When it fails the message says why. */
    fun change(@StringRes gone: Int = R.string.common_code_gone, work: (OtpVault) -> Unit) {
        viewModelScope.launch { trouble(gone) { vault.change(work) }?.let { say(it) } }
    }

    /** The same with an answer. Throws `OtpException` for what the screen has its own words for, and [VaultClosed]. */
    @Throws(OtpException::class, VaultClosed::class)
    suspend fun <T> changing(work: (OtpVault) -> T): T = vault.change(work)

    /** One write per code: one that refuses does not hold back the others. */
    fun setFavorite(ids: Collection<String>, on: Boolean) = change { vault ->
        var refused: OtpException? = null
        for (id in ids) {
            try {
                vault.setFavorite(id, on)
            } catch (e: OtpException) {
                // Among several, one that is gone needs no word: it is not in the list any more.
                if (ids.size == 1 || e !is OtpException.NotFound) refused = e
            }
        }
        refused?.let { throw it }
    }

    fun setGroup(ids: Collection<String>, groupId: String?) {
        viewModelScope.launch {
            try {
                vault.change { it.setGroup(ids.toList(), groupId) }
            } catch (e: OtpException) {
                sayFailed(e, goneOf(groupId))
            } catch (_: VaultClosed) {
                sayFailed()
            }
        }
    }

    /** What is not here any more after putting codes in [groupId] found nothing: the group or the codes. Ask after the change, the view is new by then. */
    @StringRes
    fun goneOf(groupId: String?): Int {
        val groups = (vault.state.value as? VaultState.Open)?.view?.snapshot?.groups.orEmpty()
        return if (groupId != null && groups.none { it.id == groupId }) R.string.common_group_gone else R.string.common_code_gone
    }

    /** No question: the message has Undo. */
    fun moveToTrash(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val all = ids.toList()
        viewModelScope.launch {
            trouble { vault.change { it.moveToTrash(all) } }?.let { return@launch say(it) }
            say(Message(counted(R.plurals.common_trashed, all.size), words(R.string.common_undo)) { change { it.restore(all) } })
        }
    }

    /** Null when it worked, else why it did not, in words. */
    internal suspend fun trouble(@StringRes gone: Int = R.string.common_code_gone, work: suspend () -> Unit): Int? = try {
        work()
        null
    } catch (e: OtpException) {
        wordsOf(e, gone)
    } catch (_: VaultClosed) {
        R.string.common_failed
    }

    // Copying

    fun tap(item: OtpItem, onScreen: CounterShown? = null, done: (Boolean) -> Unit = {}) = copying.tap(item, onScreen, done)
    fun newCounterCode(item: OtpItem) = copying.newCounterCode(item)
    fun copyNew(id: String, asked: Boolean = false) = copying.copyNew(id, asked)
    fun copySetupKey(key: String) = copying.copySetupKey(key)
    // Adding

    /** Saves a new code. [anyway]: also when it is here already. */
    suspend fun save(code: OtpNewCode, details: OtpDetails, anyway: Boolean = false): SaveResult {
        val before = view.value
        return try {
            val id = vault.change { it.add(code, details, anyway) }
            // A link can have brought another code in the meantime.
            if (drafts.newCode?.code === code) drafts.newCode = null
            added(id)
            // A link that came in before the first start skips the welcome page. The code saved was the first start.
            if (skipsWelcome) firstStartDone()
            val isFirst = before != null && before.snapshot.items.isEmpty() && before.snapshot.trash.isEmpty()
            val hasCopy = before != null && (before.sync.on || before.backup.lastSavedMs != null)
            if (isFirst && !hasCopy && phone.value?.secondCopyShown == false) secondCopyAsked.value = true
            SaveResult.Saved(id)
        } catch (e: OtpException.AlreadyHere) {
            SaveResult.AlreadyHere(e.id)
        } catch (e: OtpException) {
            SaveResult.Failed(e)
        } catch (_: VaultClosed) {
            SaveResult.Failed(null)
        }
    }

    /** A code is new on the list, or back from the Trash: its row is tinted for a moment, and the message says so. */
    fun added(id: String) {
        // Over an account page there is no place for our message: it would wait, and turn up on the list later.
        if (!codeOver) say(R.string.common_code_added)
        copying.rowMarks.update { it.copy(added = id) }
        viewModelScope.launch {
            delay(ADDED_SHOWN)
            copying.rowMarks.update { if (it.added == id) it.copy(added = null) else it }
        }
    }

    /** The sheet about a second copy was answered or closed. It does not come back. */
    fun secondCopyDone() {
        secondCopyAsked.value = false
        viewModelScope.launch { settings.setSecondCopyShown() }
    }

    /**
     * Gives [text], from the camera or a picture, to the scan that is going on. The same scan serves the scanner and the pictures. Afterwards
     * ask [routeFor] where to go.
     */
    suspend fun feed(text: String): OtpScanResult {
        val scan = drafts.scan ?: withContext(Dispatchers.IO) { OtpScan() }.also { drafts.scan = it }
        val found = withContext(Dispatchers.IO) { scan.feed(text) }
        if (found is OtpScanResult.Part && drafts.scan === scan) {
            val have = found.have.toInt()
            drafts.parts = ScanParts(have, found.total.toInt(), newExport = have <= (drafts.parts?.have ?: 0))
        }
        return found
    }

    /** The screen for what was found, with the draft put in its place. Null: stay; the result itself says what is missing or wrong. */
    fun routeFor(found: OtpScanResult, fromLink: Boolean = false): Route? = when (found) {
        is OtpScanResult.Code -> {
            drafts.newCode = NewCodeDraft(found.code, fromLink)
            Route.CheckCode
        }
        is OtpScanResult.Import -> {
            drafts.import = ImportDraft(found.import)
            Route.ImportOverview
        }
        else -> null
    }

    /** `otpauth://…` from another app. Nothing is saved without a tap. */
    private fun openLink(link: String) {
        viewModelScope.launch {
            comesBeforeWelcome()
            // While the vault can't be opened the list says so, and that comes first. The link waits.
            vault.state.first { it is VaultState.Open }
            when (val found = feed(link)) {
                is OtpScanResult.Code -> routeFor(found, fromLink = true)?.let { asked.send(it) }
                is OtpScanResult.NotACode -> when (found.reason) {
                    OtpNotACode.UNSUPPORTED_KIND -> say(R.string.common_link_unsupported)
                    OtpNotACode.NEWER_EXPORT -> say(Message("${words(R.string.add_qr_newer)} ${words(R.string.add_qr_newer_text)}"))
                    else -> say(R.string.common_link_damaged)
                }
                // An export, or one part of it, also a part that is in already.
                else -> exportLink = found
            }
        }
    }

    /** What starts the app comes first. What comes while somebody may be creating an account on the welcome page waits. */
    private suspend fun comesBeforeWelcome() {
        if (phone.first { it != null }?.firstStartDone == false && !welcomeWasShown) skipsWelcome = true
    }

    private var looking: Job? = null

    /** Another app shared something with [intent]. Nothing is read before it is on the screen, and nothing is saved without a tap. */
    fun takeShared(intent: Intent) {
        looking?.cancel()
        looking = viewModelScope.launch {
            comesBeforeWelcome()
            // Not waited for longer than this: the app behind an address may never answer. Then it is read as a file, on a page with a way out.
            val asked = viewModelScope.async(Dispatchers.IO) { handedOver(parts, intent, parts.contentResolver::getType) }
            withTimeoutOrNull(TYPE_WAIT) { asked.join() }
            val shared = if (asked.isCompleted) asked.await() else handedOver(parts, intent) { null }
            if (shared == null) say(R.string.import_failed) else handed = shared
        }
    }

    // Import and restore

    suspend fun openFile(uri: Uri, source: OtpSource?, restore: Boolean): Route = files.openFile(uri, source, restore)
    suspend fun openFile(file: PickedFile, password: String?): Route? = files.openFile(file, password)
    suspend fun finishImport(picks: List<UInt>, keepGroups: Boolean, left: List<OtpImportRow>): Boolean = files.finishImport(picks, keepGroups, left)

    // Backup

    /** "Beebeeb 2FA backup 2026-12-22.bb2fa" */
    fun backupName(): String = "Beebeeb 2FA backup ${LocalDate.now()}.bb2fa"
    // The banner and the vault that does not open

    /** The cross of the banner about a backup. It comes back after 7 days, or when there are 5 more codes. */
    fun closeBackupBanner() {
        val codes = view.value?.snapshot?.items?.size ?: return
        choose { closeBackupBanner(codes) }
    }

    /** "Not now", when the codes on the account can't be opened here. The question stays on the page Sync, and comes back the next time the app starts. */
    fun masterKeyChangedLater() {
        keyChangedLater.value = true
    }

    fun tryOpenAgain() {
        viewModelScope.launch { vault.open(); parts.endSync() }
    }

    /** "Start empty", after the question. */
    fun startEmpty() {
        viewModelScope.launch {
            if (!vault.startOver(keepOld = false) && vault.state.value !is VaultState.Open) sayFailed()
        }
    }

    fun firstStartDone() {
        startedNow.value = true
        viewModelScope.launch { settings.setFirstStartDone() }
    }

    private companion object {
        const val GATE_HOME = "Home"
        const val ADDED_SHOWN = 2_000L
        const val TYPE_WAIT = 3_000L
    }
}
