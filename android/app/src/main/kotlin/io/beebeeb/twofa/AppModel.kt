package io.beebeeb.twofa

import android.app.Application
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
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
import io.beebeeb.twofa.vault.LAST_SECONDS
import io.beebeeb.twofa.vault.LiveCode
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import io.beebeeb.twofa.vault.VaultView
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.Collator
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpAccountRisk
import uniffi.beebeeb_uniffi.OtpDetails
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpGroup
import uniffi.beebeeb_uniffi.OtpImportRow
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpKind
import uniffi.beebeeb_uniffi.OtpNewCode
import uniffi.beebeeb_uniffi.OtpNotACode
import uniffi.beebeeb_uniffi.OtpScan
import uniffi.beebeeb_uniffi.OtpScanResult
import uniffi.beebeeb_uniffi.OtpSource
import uniffi.beebeeb_uniffi.OtpSyncOutcome
import uniffi.beebeeb_uniffi.OtpSyncState
import uniffi.beebeeb_uniffi.OtpVault
import uniffi.beebeeb_uniffi.otpReadFile
import uniffi.beebeeb_uniffi.otpSpaced

/**
 * The codes in the order of the person: the favorites, then the rest. [fromPass]: those of Beebeeb Pass, which can only be seen and copied
 * here. They are in nothing else: [all] and [find] are about the own codes.
 */
@Immutable
class CodeList(
    val favorites: List<OtpItem>,
    val rest: List<OtpItem>,
    val groups: List<OtpGroup>,
    val trash: List<OtpItem>,
    val fromPass: List<OtpItem>,
) {
    val all: List<OtpItem> = favorites + rest
    fun find(id: String): OtpItem? = all.find { it.id == id }
    /** Also one from Pass. Only for searching and copying. */
    fun findAny(id: String): OtpItem? = find(id) ?: fromPass.find { it.id == id }
    fun group(id: String?): OtpGroup? = groups.find { it.id == id }
}

/** A counter code that was just made. [used] is the number it was made with. What stands on the screen is what a tap copies: see [standsAt]. */
class CounterShown(val code: String, val used: ULong, val madeAtMs: Long) {
    val digits: String = otpSpaced(code)

    /**
     * It is on the screen for 2 minutes, or 30 seconds when codes are hidden ([hide]). [now] can be a little before the code was made: the clock
     * of the screen goes on once a second. When somebody sets the clock back further than that, the code is gone.
     */
    fun standsAt(now: Long, hide: Boolean): Boolean = now in madeAtMs - 2_000L until madeAtMs + if (hide) 30_000L else 120_000L
}

/** What happened to a row a moment ago. Not in the vault, and gone with the app. */
@Immutable
data class Marks(
    /** The row that says "Copied", for 2 seconds. */
    val copied: String? = null,
    /** The new row, shortly tinted. */
    val added: String? = null,
    /** With "Hide codes until tapped": the time until which a code may be read. */
    val shown: Map<String, Long> = emptyMap(),
    val counters: Map<String, CounterShown> = emptyMap(),
)

/**
 * The one banner above the list, the most important first. What is wrong with the account itself (`AccountGate.Banner`) stands above it and
 * never takes its place: a frozen account can last, and a backup matters most then.
 */
sealed interface CodesBanner {
    /** The codes are gone from the account. The app also opens that question by itself. */
    data object EmptiedElsewhere : CodesBanner
    /** The codes on the account were locked with another key. */
    data object MasterKeyChanged : CodesBanner
    /** Sync waits until somebody signs in again. */
    data object SignedOut : CodesBanner
    /** The code of the person's own Beebeeb account is in no backup file. There is no way to close this one. */
    data class OwnAccountCode(val id: String) : CodesBanner
    /** The account holds as many codes as it can. */
    data object LimitReached : CodesBanner
    /** The codes are only on this phone. */
    data object NoBackup : CodesBanner
}

/** A message at the bottom of whatever screen is on top. */
class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})

sealed interface SaveResult {
    class Saved(val id: String) : SaveResult
    /** Such a code is on the list or in the Trash. */
    class AlreadyHere(val id: String) : SaveResult
    /** [why] is null when the vault is not open. The screen says it. */
    class Failed(val why: OtpException?) : SaveResult
}

/** Everything the screens know and do. One for the activity, so that it survives turning the phone. Used on the main thread. */
class AppModel(application: Application) : AndroidViewModel(application) {
    private val parts = application as TwoFactorApp
    val vault = parts.vault
    val gate = parts.gate
    val sync = parts.sync
    val pass = parts.pass
    val settings = parts.settings
    private val clipboard = parts.copy

    val drafts = Drafts()

    /** A new code is being checked over an account page or a sign-in, which stays as it is. */
    var codeOver by mutableStateOf(false)

    /** What an export link gave. It may take the place of what is open, so Pages asks first. */
    var exportLink by mutableStateOf<OtpScanResult?>(null)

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

    /** Everything in the open vault. Null while it is not open. */
    val view: StateFlow<VaultView?> = vault.state.map { (it as? VaultState.Open)?.view }
        .stateIn(viewModelScope, SharingStarted.Eagerly, (vault.state.value as? VaultState.Open)?.view)

    /** The codes in the order that is chosen in the settings. Null while the vault is not open. */
    val list: StateFlow<CodeList?> = combine(view, settings.values, gate.who) { view, phone, who ->
        if (view == null || phone == null) null else inOrder(view, phone.order, if (phone.fromPass) fromPass(view, who) else emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val rowMarks = MutableStateFlow(Marks())
    val marks: StateFlow<Marks> = rowMarks.asStateFlow()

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

    private val tapping = Mutex()
    private var copiedTimer: Job? = null
    /** One file at a time. Going back does not stop the lock of a file that is being opened, and an Ente Auth file takes a gigabyte. */
    private val opening = Mutex()

    init {
        viewModelScope.launch {
            vault.state.filterIsInstance<VaultState.Open>().first()
            // Android keeps the app for days: what is in the Trash for longer than 30 days goes each time the app comes to the front.
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                trouble { if (vault.read { it.cleanTrash() } > 0u) vault.touched() }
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
        viewModelScope.launch {
            parts.links.receiveAsFlow().collect { openLink(it) }
        }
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

    private fun words(@StringRes text: Int, vararg values: Any): String = parts.getString(text, *values)

    private fun counted(@PluralsRes text: Int, count: Int): String = parts.resources.getQuantityString(text, count, count)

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
    @StringRes
    private suspend fun trouble(@StringRes gone: Int = R.string.common_code_gone, work: suspend () -> Unit): Int? = try {
        work()
        null
    } catch (e: OtpException) {
        wordsOf(e, gone)
    } catch (_: VaultClosed) {
        R.string.common_failed
    }

    // Copying

    /**
     * A tap on a row: copies the code and shows it when codes are hidden. For a counter code it makes a new one, unless one stands there:
     * [onScreen] is the one that was drawn under the finger, and that is the one that is copied.
     */
    fun tap(item: OtpItem, onScreen: CounterShown? = null) = copy(item, newCounterCode = false, onScreen)

    /** The refresh icon of a counter code. */
    fun newCounterCode(item: OtpItem) = copy(item, newCounterCode = true)

    /**
     * The code that was just saved over an account page or a sign-in is copied for the page under it. No message of ours: that would wait and
     * turn up on the list later. A counter code is not copied and not used up. [asked]: the person tapped "Copy code" for a code that was here
     * already. Then a counter code is made and copied too, and what goes wrong is said.
     */
    fun copyNew(id: String, asked: Boolean = false) {
        val item = (vault.state.value as? VaultState.Open)?.view?.snapshot?.items?.find { it.id == id }
        if (item == null) {
            if (asked) toast(R.string.common_code_gone)
            return
        }
        val counter = item.options.kind is OtpKind.Hotp
        if (counter && !asked) return
        viewModelScope.launch {
            tapping.withLock {
                val why = trouble {
                    if (counter) return@trouble copyCounterCode(id, fresh = false, onScreen = null, tell = ::toast)
                    val now = System.currentTimeMillis()
                    val live = LiveCode(vault.read { it.codeAt(id, now) })
                    val left = live.secondsLeft(now)
                    val next = live.code.next?.takeIf { left <= LAST_SECONDS && phone.value?.copyNext == true }
                    if (clipboard.copy(next ?: live.code.code)) {
                        val period = live.code.validUntilMs - live.code.validFromMs
                        val until = live.code.validUntilMs + if (next == null) 0L else period
                        rowMarks.update { it.copy(shown = it.shown.filterValues { end -> end > now } + (id to until)) }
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
        Toast.makeText(parts, text, if (isCopied) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
    }

    private fun copy(item: OtpItem, newCounterCode: Boolean, onScreen: CounterShown? = null) {
        viewModelScope.launch {
            // One after the other: two quick taps on a counter code must not use up two numbers.
            tapping.withLock {
                trouble { if (item.options.kind is OtpKind.Hotp) copyCounterCode(item.id, newCounterCode, onScreen) else copyTimeCode(item.id) }?.let { say(it) }
            }
        }
    }

    private suspend fun copyTimeCode(id: String) {
        val now = System.currentTimeMillis()
        val live = LiveCode(vault.read { it.codeAt(id, now) })
        val left = live.secondsLeft(now)
        val next = live.code.next?.takeIf { left <= LAST_SECONDS && phone.value?.copyNext == true }
        if (!clipboard.copy(next ?: live.code.code)) return sayFailed()
        val period = live.code.validUntilMs - live.code.validFromMs
        val until = live.code.validUntilMs + if (next == null) 0L else period
        rowMarks.update { it.copy(shown = it.shown.filterValues { end -> end > now } + (id to until)) }
        copied(id)
        say(Message(if (next == null) words(R.string.common_copied) else counted(R.plurals.common_copied_next, left)))
    }

    private suspend fun copyCounterCode(id: String, fresh: Boolean, onScreen: CounterShown?, tell: (Int) -> Unit = { say(it) }) {
        val now = System.currentTimeMillis()
        // Until the choices of this phone are known the codes are hidden.
        val hide = phone.value?.hideCodes != false
        val known = rowMarks.value.counters[id]?.takeIf { !fresh && (it === onScreen || it.standsAt(now, hide)) }
        val shown = known ?: vault.change { open ->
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
        if (clipboard.copy(key.filterNot { it.isWhitespace() })) say(R.string.common_copied) else sayFailed()
    }

    private fun copied(id: String) {
        rowMarks.update { it.copy(copied = id) }
        copiedTimer?.cancel()
        copiedTimer = viewModelScope.launch {
            launch { settings.rememberCopied(id) }
            delay(COPIED_SHOWN)
            rowMarks.update { it.copy(copied = null) }
        }
    }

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
        rowMarks.update { it.copy(added = id) }
        viewModelScope.launch {
            delay(ADDED_SHOWN)
            rowMarks.update { if (it.added == id) it.copy(added = null) else it }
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
            // A link that starts the app: its code comes first. One that comes while somebody may be creating an account there waits.
            if (phone.first { it != null }?.firstStartDone == false && !welcomeWasShown) skipsWelcome = true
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

    // Import and restore

    /** Opens the file that Android's picker gave, and says where to go: the password, the overview or what is wrong. */
    suspend fun openFile(uri: Uri, source: OtpSource?, restore: Boolean): Route {
        val (bytes, trouble) = withContext<Pair<ByteArray?, FileTrouble?>>(Dispatchers.IO) {
            try {
                val read = if ((sizeOf(uri) ?: 0L) > FILE_MOST) null else readAtMost(uri, FILE_MOST)
                read to if (read == null) FileTrouble.TooLarge else null
            } catch (_: IOException) {
                null to FileTrouble.Unreadable
            } catch (_: RuntimeException) {
                // Another app gives the file, and it may refuse in any way it likes.
                null to FileTrouble.Unreadable
            }
        }
        // Also when it can't be read: "Try again" has to know what the person was looking for.
        val file = PickedFile(withContext(Dispatchers.IO) { nameOf(uri) }, bytes ?: ByteArray(0), source, restore)
        drafts.file = file
        if (trouble != null) return failed(trouble)
        return openFile(file, password = null) ?: Route.ImportPassword
    }

    /** With the password the person typed. Takes a second, or ten. Null: that password does not open this file. */
    suspend fun openFile(file: PickedFile, password: String?): Route? = try {
        val import = opening.withLock { withContext(Dispatchers.IO) { otpReadFile(file.name, file.bytes, password) } }
        drafts.import = ImportDraft(import, file.restore)
        // Without a password anybody can read it, and it is not needed any more.
        if (password == null) forget(file)
        Route.ImportOverview
    } catch (e: CancellationException) {
        forget(file)
        throw e
    } catch (e: OtpException) {
        when (e) {
            is OtpException.NeedsPassword, is OtpException.WrongPassword -> if (password == null) Route.ImportPassword else null
            is OtpException.NotRecognized -> failed(FileTrouble.NotRecognized)
            is OtpException.Damaged -> failed(FileTrouble.Damaged)
            is OtpException.TooLarge -> failed(FileTrouble.TooLarge)
            is OtpException.NewerVersion -> failed(FileTrouble.NewerVersion)
            is OtpException.NothingFound -> failed(FileTrouble.NothingFound)
            is OtpException.Internal -> failed(if ("memory" in e.detail && !isOurs(file)) FileTrouble.NoMemory else FileTrouble.Unreadable)
            else -> failed(FileTrouble.Unreadable)
        }
    }

    private fun forget(file: PickedFile) {
        file.bytes.fill(0)
        if (drafts.file === file) drafts.file = null
    }

    /** The advice about memory is for Ente Auth. A backup file of ours can't be exported again. */
    private fun isOurs(file: PickedFile): Boolean =
        file.bytes.decodeToString(0, minOf(file.bytes.size, 1024)).contains("\"beebeeb-2fa-backup\"")

    private fun failed(why: FileTrouble): Route {
        drafts.failed = why
        // The password page stays open when there is too little memory. Otherwise only what the person was looking for is needed, for "Try again".
        if (why != FileTrouble.NoMemory) drafts.file?.let {
            drafts.file = PickedFile(it.name, ByteArray(0), it.source, it.restore)
            it.bytes.fill(0)
        }
        return Route.ImportFailed
    }

    /**
     * Puts the chosen rows of [Drafts.import] in the vault; [Drafts.imported] says what became of them. [left]: the new codes that were not
     * chosen. False: the message was shown.
     */
    suspend fun finishImport(picks: List<UInt>, keepGroups: Boolean, left: List<OtpImportRow>): Boolean {
        val draft = drafts.import ?: return false
        return try {
            val imported = vault.slow { open ->
                val report = open.`import`(draft.import, picks, keepGroups)
                val source = draft.import.source()
                Imported(report, source, draft.import.skipped(), left, source == OtpSource.BEEBEEB_BACKUP)
            }
            vault.touched()
            // Only a restored backup holds the codes of an old unreadable file. Another app's export does not.
            if (imported.source == OtpSource.BEEBEEB_BACKUP) vault.dropOld()
            drafts.clear()
            drafts.imported = imported
            // A link that came in before the first start skips the welcome page. The import was the page.
            if (skipsWelcome) firstStartDone()
            true
        } catch (_: OtpException.Storage) {
            say(R.string.import_full)
            false
        } catch (_: OtpException.TooMany) {
            say(R.string.import_too_many)
            false
        } catch (_: OtpException) {
            sayFailed()
            false
        } catch (_: VaultClosed) {
            sayFailed()
            false
        }
    }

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
        viewModelScope.launch { vault.open() }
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

    private fun bannerFor(view: VaultView?, phone: PhoneValues?, who: Who, keyChangedLater: Boolean): CodesBanner? {
        if (view == null || phone == null || who == Who.Loading) return null
        val outcome = view.sync.outcome
        val risk = view.risk
        val codes = view.snapshot.items.size
        return when {
            outcome is OtpSyncOutcome.EmptiedElsewhere -> CodesBanner.EmptiedElsewhere
            // Before a new master key: nothing can be done about that while signed out, and signing in may bring the right key.
            view.sync.on && (who is Who.SignedOut || outcome is OtpSyncOutcome.SignedOut) -> CodesBanner.SignedOut
            outcome is OtpSyncOutcome.KeyChanged && view.sync.on && !keyChangedLater -> CodesBanner.MasterKeyChanged
            risk is OtpAccountRisk.NoOtherCopy -> CodesBanner.OwnAccountCode(risk.id)
            view.sync.on && outcome is OtpSyncOutcome.LimitReached -> CodesBanner.LimitReached
            codes == 0 || accountHasCopy(view.sync) || view.backup.lastSavedMs != null -> null
            else -> CodesBanner.NoBackup.takeIf {
                val closed = phone.backupBannerClosedAt
                closed == null || codes >= phone.backupBannerCodes + BANNER_CODES || System.currentTimeMillis() - closed !in 0..BANNER_TIME
            }
        }
    }

    /** Everything here is on the account too, where a new phone can read it. */
    private fun accountHasCopy(sync: OtpSyncState): Boolean {
        if (!sync.on || sync.lastSyncedMs == null) return false
        return when (sync.outcome) {
            is OtpSyncOutcome.ReadOnly -> sync.waiting == 0u
            is OtpSyncOutcome.NotEnabled, is OtpSyncOutcome.KeyChanged, is OtpSyncOutcome.EmptiedElsewhere -> false
            else -> true
        }
    }

    /** What the vault has from Pass, for the person it belongs to. Until it is known who is signed in, what is there is shown. */
    private fun fromPass(view: VaultView, who: Who): List<OtpItem> = when (who) {
        Who.Loading -> view.snapshot.fromPass
        is Who.SignedIn -> if (view.snapshot.passUserId == who.userId) view.snapshot.fromPass else emptyList()
        is Who.SignedOut -> emptyList()
    }

    private fun inOrder(view: VaultView, order: Order, fromPass: List<OtpItem>): CodeList {
        val (favorites, rest) = view.snapshot.items.partition { it.favorite }
        val ordered: (List<OtpItem>) -> List<OtpItem> = when (order) {
            Order.Own -> { items -> items }
            Order.Name -> {
                val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
                val byName = Comparator<OtpItem> { a, b -> collator.compare(a.service, b.service) }
                    .then { a, b -> collator.compare(a.account, b.account) }
                ({ items -> items.sortedWith(byName) })
            }
        }
        return CodeList(ordered(favorites), ordered(rest), view.snapshot.groups, view.snapshot.trash, ordered(fromPass))
    }

    private fun nameOf(uri: Uri): String = try {
        parts.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
        }
    } catch (_: RuntimeException) {
        null
    } ?: uri.lastPathSegment.orEmpty()

    /** Null when the app that gives the file does not say. */
    private fun sizeOf(uri: Uri): Long? = try {
        parts.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    } catch (_: RuntimeException) {
        null
    }

    /** Null when it is larger than [most]. */
    @Throws(IOException::class)
    private fun readAtMost(uri: Uri, most: Int): ByteArray? {
        val input = parts.contentResolver.openInputStream(uri) ?: throw IOException("no file")
        return input.use {
            val out = ByteArrayOutputStream()
            val part = ByteArray(64 * 1024)
            while (true) {
                val read = it.read(part)
                if (read < 0) break
                if (out.size() + read > most) return null
                out.write(part, 0, read)
            }
            out.toByteArray()
        }
    }

    private companion object {
        const val GATE_HOME = "Home"
        const val COPIED_SHOWN = 2_000L
        const val ADDED_SHOWN = 2_000L
        const val BANNER_CODES = 5
        const val BANNER_TIME = 7L * 24 * 60 * 60 * 1000
        const val FILE_MOST = 32 * 1024 * 1024
    }
}
