package io.beebeeb.twofa.add

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.AField
import io.beebeeb.kit.AFieldKind
import io.beebeeb.kit.AFields
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.NewCodeDraft
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.detail.GroupField
import io.beebeeb.twofa.detail.GroupPickerSheet
import io.beebeeb.twofa.ui.BigCode
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.NAME_MOST
import io.beebeeb.twofa.ui.upTo
import io.beebeeb.twofa.vault.LiveCode
import io.beebeeb.twofa.vault.rememberNow
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpDetails
import uniffi.beebeeb_uniffi.OtpKind
import uniffi.beebeeb_uniffi.OtpNewCode
import uniffi.beebeeb_uniffi.OtpOptions

/** What is being checked. In memory only; it survives a lock and turning the phone. */
internal class CheckForm(private val app: AppModel) : ViewModel() {
    val saver = CodeSaver(app, viewModelScope)

    var draft by mutableStateOf<NewCodeDraft?>(null)
        private set

    /** Null until core told what is in the code. */
    var options by mutableStateOf<OtpOptions?>(null)
        private set
    var service by mutableStateOf("")
    var account by mutableStateOf("")
    var groupId by mutableStateOf<String?>(null)

    /** Saved or given up: the screen is on its way out. */
    var done = false

    init {
        app.drafts.newCode?.let(::take)
    }

    fun take(new: NewCodeDraft) {
        saver.reset()
        draft = new
        options = null
        service = ""
        account = ""
        groupId = null
        viewModelScope.launch {
            val (details, own) = withContext(Dispatchers.IO) { new.code.details() to new.code.options() }
            if (draft !== new) return@launch
            service = details.service
            account = details.account
            options = own
        }
    }

    fun save() {
        val code = draft?.code ?: return
        if (options == null || service.isBlank()) return
        saver.save(code, OtpDetails(service = service, account = account, note = "", groupId = groupId, favorite = false))
    }

    /** The code is not wanted any more. */
    fun drop() {
        done = true
        if (app.drafts.newCode === draft) app.drafts.newCode = null
        app.linkIsDone()
    }
}

/** Checks the code in `drafts.newCode` and saves it. */
@Composable
fun CheckCodeScreen(app: AppModel, nav: Nav?, onClose: () -> Unit) {
    val form = viewModel { CheckForm(app) }
    val saver = form.saver
    val draft = form.draft
    if (draft == null) {
        // Android ended the app in between, and a code that is not saved is kept nowhere.
        LaunchedEffect(form) { onClose() }
        return
    }

    val list by app.list.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val serviceField = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var asksLeave by rememberSaveable { mutableStateOf(false) }
    var picksGroup by rememberSaveable { mutableStateOf(false) }

    // A link brought another code while this one is not saved yet.
    val other = app.drafts.newCode?.takeIf { it !== draft && !form.done && !saver.saving && saver.savedId == null }

    fun leave() {
        form.drop()
        // Whatever the person was doing when the link came is still under this screen.
        if (draft.fromLink || nav == null) onClose() else nav.toCodes()
    }

    fun save() {
        asksLeave = false
        focus.clearFocus()
        if (form.service.isBlank()) serviceField.requestFocus() else form.save()
    }

    LaunchedEffect(saver.savedId) {
        val id = saver.savedId ?: return@LaunchedEffect
        // The page under this one asks for the code now. A counter code is not used up by saving it.
        if (nav == null && form.options?.kind is OtpKind.Totp) app.copyNew(id)
        val next = app.drafts.newCode?.takeIf { it !== draft }
        if (next != null) form.take(next) else leave()
    }
    LaunchedEffect(form.options) { if (form.options != null && form.service.isBlank()) serviceField.requestFocus() }
    LaunchedEffect(saver.error) { if (saver.error != null) scroll.animateScrollTo(0) }
    BackHandler { if (!saver.saving) asksLeave = true }

    AScreen(
        bar = { ABar(title = stringResource(R.string.add_check_title), onClose = { if (!saver.saving) asksLeave = true }) },
        bottom = {
            AActions {
                ABtn(
                    stringResource(R.string.add_save_code),
                    onClick = ::save,
                    enabled = form.options != null && form.service.isNotBlank(),
                    busy = saver.saving,
                    full = true,
                )
            }
        },
        snackbar = LocalMessages.current,
        scroll = scroll,
    ) {
        if (draft.fromLink) ABanner(title = null, text = stringResource(R.string.add_check_link), icon = AkIcon.Link)
        NotSavedBanner(saver)
        CodeTile(
            letter = letterOf(form.service, form.account),
            tone = toneOf(form.service, form.account),
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp).align(Alignment.CenterHorizontally),
            size = 72.dp,
        )
        AFields {
            AField(form.service, { form.service = it.upTo(NAME_MOST) }, stringResource(R.string.add_service), focusRequester = serviceField)
            AField(
                form.account, { form.account = it.upTo(NAME_MOST) }, stringResource(R.string.add_account),
                kind = AFieldKind.Username,
                imeAction = ImeAction.Done,
                onImeAction = { focus.clearFocus() },
            )
            GroupField(list?.group(form.groupId)?.name ?: stringResource(R.string.detail_none)) {
                focus.clearFocus()
                picksGroup = true
            }
        }
        form.options?.let { options ->
            val counter = options.kind is OtpKind.Hotp
            Column(Modifier.padding(start = AkSize.gutter, top = if (counter) 20.dp else 32.dp, end = AkSize.gutter, bottom = 16.dp)) {
                if (!counter) NewCode(draft.code)
                Text(
                    stringResource(if (counter) R.string.add_check_counter else R.string.add_check_hint),
                    Modifier.padding(top = 4.dp),
                    style = Ak.type.body,
                    color = Ak.colors.sub,
                )
            }
        }
    }

    if (picksGroup) {
        GroupPickerSheet(
            app,
            selected = form.groupId,
            onPick = {
                form.groupId = it
                picksGroup = false
            },
            onDismiss = { picksGroup = false },
        )
    }
    KnownCodeDialog(saver, if (nav == null) R.string.codes_menu_copy else R.string.add_known_open) { id ->
        if (nav == null) app.copyNew(id, asked = true)
        // A link that came in the meantime is checked first: nothing else would show it.
        val next = app.drafts.newCode?.takeIf { it !== draft }
        if (next != null) {
            form.take(next)
            return@KnownCodeDialog
        }
        form.drop()
        when {
            nav == null -> onClose()
            // What the link came over stays open under it.
            draft.fromLink -> nav?.replace(Route.Details(id))
            else -> nav?.fromCodes(Route.Details(id))
        }
    }
    when {
        saver.known != null -> Unit
        other != null -> UnsavedCodeDialog(
            onSave = {
                // The new one takes its place once this one is on the list.
                if (form.service.isBlank()) app.drafts.newCode = draft
                save()
            },
            onDrop = { form.take(other) },
            onDismiss = { app.drafts.newCode = draft },
        )
        asksLeave -> UnsavedCodeDialog(
            onSave = ::save,
            onDrop = {
                asksLeave = false
                form.drop()
                onClose()
            },
            onDismiss = { asksLeave = false },
        )
    }
}

/** The live code of a key that is not saved yet. */
@Composable
private fun NewCode(code: OtpNewCode) {
    val now = rememberNow()
    var live by remember(code) { mutableStateOf<LiveCode?>(null) }
    LaunchedEffect(code, now) {
        snapshotFlow { now.longValue }.collect { at ->
            val shown = live?.code
            if (shown == null || at !in shown.validFromMs until shown.validUntilMs) {
                live = withContext(Dispatchers.IO) { LiveCode(code.preview(System.currentTimeMillis())) }
            }
        }
    }
    val shown = live
    if (shown == null) Spacer(Modifier.height(64.dp)) else BigCode(shown, now)
}

// The tile while the name is typed. After saving, letter and colour come from core; this follows the same rule, so the tile stays what it was.

private fun letterOf(service: String, account: String): String {
    val first = (service + account).codePoints().filter { Character.isLetterOrDigit(it) }.findFirst()
    if (!first.isPresent) return "#"
    val upper = String(Character.toChars(first.asInt)).uppercase(Locale.ROOT)
    return String(Character.toChars(upper.codePointAt(0)))
}

private fun toneOf(service: String, account: String): Int {
    val name = service.ifBlank { account }.trim().lowercase(Locale.ROOT)
    val hash = name.encodeToByteArray().fold(0x811C9DC5u) { hash, byte -> (hash xor byte.toUByte().toUInt()) * 0x01000193u }
    return (hash % 8u).toInt() + 1
}
