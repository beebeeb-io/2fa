package io.beebeeb.twofa.add

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AField
import io.beebeeb.kit.AFieldKind
import io.beebeeb.kit.AFields
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASeg
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.NAME_MOST
import io.beebeeb.twofa.ui.upTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpAlgorithm
import uniffi.beebeeb_uniffi.OtpDetails
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpKind
import uniffi.beebeeb_uniffi.OtpNewCode
import uniffi.beebeeb_uniffi.OtpOptions
import uniffi.beebeeb_uniffi.otpDefaultOptions

/** What core has to look at. */
internal data class KeyInput(val key: String, val options: OtpOptions?)

/** The form. The setup key is in memory only, never in saved state; it survives a lock and turning the phone, and goes with the screen. */
internal class KeyForm(app: AppModel, private val saved: SavedStateHandle) : ViewModel() {
    val saver = CodeSaver(app, viewModelScope)

    private var typedService by mutableStateOf(saved.get<String>(SERVICE).orEmpty())
    private var typedAccount by mutableStateOf(saved.get<String>(ACCOUNT).orEmpty())
    var service: String
        get() = typedService
        set(value) {
            typedService = value.upTo(NAME_MOST)
            saved[SERVICE] = typedService
        }
    var account: String
        get() = typedAccount
        set(value) {
            typedAccount = value.upTo(NAME_MOST)
            saved[ACCOUNT] = typedAccount
        }
    var key by mutableStateOf("")
        private set
    var counterBased by mutableStateOf(false)
    var algorithm by mutableStateOf(OtpAlgorithm.SHA1)
    var digits by mutableIntStateOf(6)
    var period by mutableStateOf("30")
    var counter by mutableStateOf("1")

    // The last answer of core and the input it belongs to: it only counts for that input.
    private var checked by mutableStateOf<KeyInput?>(null)
    private var code by mutableStateOf<OtpNewCode?>(null)
    private var error by mutableStateOf<Int?>(null)

    /** A whole link in the field of the key brings its own options. */
    val isLink: Boolean get() = key.trim().startsWith(LINK, ignoreCase = true)

    /** Null when the period or the counter is not a number we can use. */
    val options: OtpOptions?
        get() {
            val kind = if (counterBased) {
                OtpKind.Hotp(counter = counter.trim().toULongOrNull() ?: return null)
            } else {
                OtpKind.Totp(periodSecs = period.trim().toUIntOrNull()?.takeIf { it in 1u..PERIOD_MOST } ?: return null)
            }
            return OtpOptions(kind = kind, algorithm = algorithm, digits = digits.toUByte())
        }

    val input: KeyInput get() = KeyInput(key, options)

    /** The code of what is in the fields right now. */
    val valid: OtpNewCode? get() = code.takeIf { checked == input }
    val keyError: Int? get() = error
    val canSave: Boolean get() = valid != null && service.isNotBlank()

    /** Capitals, and no line breaks. A pasted link stays as it is. */
    fun type(text: String) {
        val wasLink = isLink
        val line = text.filterNot { it == '\n' || it == '\r' }
        key = if (line.trim().startsWith(LINK, ignoreCase = true)) line else line.map { it.uppercaseChar() }.joinToString("")
        if (wasLink && !isLink) {
            // What the link said goes with it.
            counterBased = false
            algorithm = OtpAlgorithm.SHA1
            digits = 6
            period = "30"
            counter = "1"
        }
    }

    suspend fun check(input: KeyInput) {
        if (input.key.isBlank()) return answer(input, null, null)
        // Wrong numbers under Advanced do not matter for a link.
        if (input.options == null && !isLink) return answer(input, null, null)
        try {
            val (found, details, own) = withContext(Dispatchers.IO) {
                val found = OtpNewCode.fromKey(input.key, input.options ?: otpDefaultOptions())
                Triple(found, found.details(), found.options())
            }
            if (input != this.input) return
            val link = isLink
            answer(input, found, null)
            if (link) fillIn(details, own)
        } catch (e: OtpException) {
            if (input == this.input) answer(input, null, if (tooShort(input.key)) null else textOf(e))
        }
    }

    private fun answer(input: KeyInput, found: OtpNewCode?, why: Int?) {
        checked = input
        code = found
        error = why
    }

    /** One letter is no key yet, and neither is the start of a link; that is no mistake. */
    private fun tooShort(text: String): Boolean = text.trim().length < 2 || LINK.startsWith(text.trim(), ignoreCase = true)

    private fun textOf(why: OtpException): Int = when (why) {
        is OtpException.BadKey, is OtpException.BadLink -> R.string.add_key_wrong
        is OtpException.UnsupportedKind, is OtpException.UnsupportedOptions -> R.string.add_qr_unsupported
        else -> R.string.common_failed
    }

    /** Shows what the link says, and never replaces a name that was typed. */
    private fun fillIn(details: OtpDetails, own: OtpOptions) {
        if (service.isBlank()) service = details.service
        if (account.isBlank()) account = details.account
        algorithm = own.algorithm
        digits = own.digits.toInt()
        when (val kind = own.kind) {
            is OtpKind.Totp -> {
                counterBased = false
                period = kind.periodSecs.toString()
            }
            is OtpKind.Hotp -> {
                counterBased = true
                counter = kind.counter.toString()
            }
        }
    }

    fun save() {
        val code = valid ?: return
        if (service.isBlank()) return
        saver.save(code, OtpDetails(service = service, account = account, note = "", groupId = null, favorite = false))
    }

    override fun onCleared() {
        key = ""
        checked = null
        code = null
    }

    private companion object {
        const val SERVICE = "service"
        const val ACCOUNT = "account"
        const val LINK = "otpauth://"
        const val PERIOD_MOST = 86_400u
    }
}

/** A setup key by hand. */
@Composable
fun EnterKeyScreen(app: AppModel, nav: Nav) {
    val form = viewModel { KeyForm(app, createSavedStateHandle()) }
    val saver = form.saver
    val focus = LocalFocusManager.current
    val serviceField = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var started by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var asksLeave by rememberSaveable { mutableStateOf(false) }
    val done = { focus.clearFocus() }

    fun close() {
        if (saver.saving) return
        if (form.valid != null) asksLeave = true else nav.back()
    }

    fun save() {
        asksLeave = false
        focus.clearFocus()
        if (form.service.isBlank()) serviceField.requestFocus() else form.save()
    }

    val input = form.input
    // A wrong number keeps it open. A tap does not close it then either, or it would shut at the first digit that makes the number right.
    val wrongNumber = form.options == null && !form.isLink
    val open = advanced || wrongNumber
    LaunchedEffect(input) { form.check(input) }
    LaunchedEffect(Unit) {
        if (!started) serviceField.requestFocus()
        started = true
    }
    LaunchedEffect(saver.savedId) { if (saver.savedId != null) nav.toCodes() }
    LaunchedEffect(saver.error) { if (saver.error != null) scroll.animateScrollTo(0) }
    BackHandler(enabled = form.valid != null || saver.saving, onBack = ::close)

    AScreen(
        bar = {
            ABar(
                title = stringResource(R.string.add_enter_key),
                onClose = ::close,
                textAction = ATextAction(stringResource(R.string.common_save), enabled = form.canSave && !saver.saving, main = true, onClick = ::save),
            )
        },
        snackbar = LocalMessages.current,
        scroll = scroll,
    ) {
        NotSavedBanner(saver)
        AFields(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
            AField(form.service, { form.service = it }, stringResource(R.string.add_service), focusRequester = serviceField)
            AField(form.account, { form.account = it }, stringResource(R.string.add_account), kind = AFieldKind.Username)
            AField(
                form.key, form::type, stringResource(R.string.add_key),
                kind = AFieldKind.Code,
                error = form.keyError?.let { stringResource(it) },
                mono = true,
                imeAction = ImeAction.Done,
                onImeAction = done,
            )
        }
        ARow(
            stringResource(R.string.add_advanced),
            Modifier.semantics {
                if (open) collapse { if (!wrongNumber) advanced = false; !wrongNumber } else expand { advanced = true; true }
            },
            trailing = { AIcon(if (open) AkIcon.ChevronUp else AkIcon.ChevronDown, size = 20.dp, tint = Ak.colors.glyph) },
            onClick = { advanced = wrongNumber || !advanced },
        )
        if (open) Advanced(form, done)
    }

    KnownCodeDialog(saver) { id -> nav.fromCodes(Route.Details(id)) }
    if (asksLeave && saver.known == null) {
        UnsavedCodeDialog(
            onSave = ::save,
            onDrop = {
                asksLeave = false
                nav.back()
            },
            onDismiss = { asksLeave = false },
        )
    }
}

@Composable
private fun Advanced(form: KeyForm, done: () -> Unit) {
    // A link says these things itself.
    val free = !form.isLink
    AFields(Modifier.padding(bottom = 16.dp)) {
        Text(stringResource(R.string.add_advanced_hint), style = Ak.type.sub, color = Ak.colors.sub)
        Choice(
            stringResource(R.string.add_kind),
            listOf(stringResource(R.string.add_kind_time), stringResource(R.string.add_kind_counter)),
            selected = if (form.counterBased) 1 else 0,
            enabled = free,
        ) { form.counterBased = it == 1 }
        Choice(stringResource(R.string.add_algorithm), ALGORITHMS.map { it.second }, ALGORITHMS.indexOfFirst { it.first == form.algorithm }, free) {
            form.algorithm = ALGORITHMS[it].first
        }
        Choice(stringResource(R.string.add_digits), DIGITS.map { it.toString() }, DIGITS.indexOf(form.digits), free) { form.digits = DIGITS[it] }
        val wrong = free && form.options == null
        if (form.counterBased) {
            AField(
                form.counter, { form.counter = it }, stringResource(R.string.add_counter),
                kind = AFieldKind.Number,
                error = if (wrong) stringResource(R.string.add_counter_wrong) else null,
                enabled = free,
                imeAction = ImeAction.Done,
                onImeAction = done,
            )
        } else {
            AField(
                form.period, { form.period = it }, stringResource(R.string.add_period),
                kind = AFieldKind.Number,
                error = if (wrong) stringResource(R.string.add_period_wrong) else null,
                enabled = free,
                imeAction = ImeAction.Done,
                onImeAction = done,
            )
        }
    }
}

@Composable
private fun Choice(label: String, items: List<String>, selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Column {
        Text(label, Modifier.padding(bottom = 6.dp).alpha(if (enabled) 1f else 0.38f), style = Ak.type.label, color = Ak.colors.ink2)
        ASeg(items, selected, onSelect, Modifier.fillMaxWidth(), enabled = enabled)
    }
}

private val ALGORITHMS = listOf(OtpAlgorithm.SHA1 to "SHA-1", OtpAlgorithm.SHA256 to "SHA-256", OtpAlgorithm.SHA512 to "SHA-512")
private val DIGITS = listOf(6, 7, 8)
