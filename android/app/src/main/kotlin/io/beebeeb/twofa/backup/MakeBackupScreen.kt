package io.beebeeb.twofa.backup

import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.AField
import io.beebeeb.kit.AFieldKind
import io.beebeeb.kit.AFields
import io.beebeeb.kit.ANote
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.AStrength
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpPasswordCheck
import uniffi.beebeeb_uniffi.otpCheckBackupPassword

/** The password lives here, in memory only. [saved] knows one thing: whether Android's save screen is open for a file that is ready. */
private class MakeStep(private val app: AppModel, private val saved: SavedStateHandle) : ViewModel() {
    var password by mutableStateOf("")
        private set
    var again by mutableStateOf("")
        private set

    /** What core says about the password, and which one that was. */
    var check by mutableStateOf<OtpPasswordCheck?>(null)
        private set
    private var checked by mutableStateOf<String?>(null)

    var busy by mutableStateOf(false)
        private set
    /** Copying: too late to cancel. */
    var copying by mutableStateOf(false)
        private set
    /** The locked file is ready and wants a place. */
    var ready by mutableStateOf(false)
        private set
    var done by mutableStateOf(false)
        private set
    var trouble by mutableStateOf(false)
        private set

    val tooEasy: Boolean get() = checked == password && check?.ok == false && password.codePointCount(0, password.length) >= (check?.minLength?.toInt() ?: 0)
    val differ: Boolean get() = !password.startsWith(again)
    val canMake: Boolean get() = checked == password && check?.ok == true && password == again

    private val file = BackupFile(app.getApplication<Application>())
    private var checking: Job? = null

    private var choosing: Boolean
        get() = saved.get<Boolean>(CHOOSING) ?: false
        set(value) {
            saved[CHOOSING] = value
        }

    private val start: Job = viewModelScope.launch {
        val place = file.cutOff()
        if (!choosing) file.drop() else if (place != null) save(place)
    }

    init {
        look()
    }

    fun type(text: String) {
        password = text
        look()
    }

    fun typeAgain(text: String) {
        again = text
    }

    private fun look() {
        val text = password
        checking?.cancel()
        checking = viewModelScope.launch {
            if (text.isNotEmpty()) delay(120)
            check = withContext(Dispatchers.IO) { otpCheckBackupPassword(text) }
            checked = text
        }
    }

    fun make() {
        if (busy || !canMake) return
        val word = password
        busy = true
        trouble = false
        viewModelScope.launch {
            try {
                start.join()
                file.keep(app.vault.slow { it.makeBackup(word) })
                ready = true
            } catch (_: IOException) {
                app.say(R.string.import_full)
            } catch (_: OtpException) {
                app.sayFailed()
            } catch (_: VaultClosed) {
                app.sayFailed()
            } finally {
                busy = false
                if (!ready) withContext(NonCancellable) { file.drop() }
            }
        }
    }

    /** Android's save screen opens. */
    fun asking() {
        ready = false
        choosing = true
    }

    /** What the person chose there; null for nothing. */
    fun chosen(place: Uri?) {
        if (place != null) return save(place)
        choosing = false
        viewModelScope.launch { file.drop() }
    }

    fun noPlace() {
        chosen(null)
        trouble = true
    }

    private fun save(place: Uri) {
        if (copying) return
        busy = true
        copying = true
        trouble = false
        viewModelScope.launch {
            try {
                val good = file.copyTo(place)
                choosing = false
                if (good) {
                    noteSaved()
                    done = true
                } else {
                    trouble = true
                }
            } finally {
                busy = false
                copying = false
            }
        }
    }

    /** The vault notes when the last backup was. The file is good, also when that fails. */
    private suspend fun noteSaved() {
        // Android may have ended the app in between: then the vault is only just opening.
        app.vault.state.first { it != VaultState.Opening }
        try {
            app.vault.read { it.backupSaved() }
        } catch (_: OtpException) {
        } catch (_: VaultClosed) {
        }
        app.vault.reload()
    }

    override fun onCleared() {
        password = ""
        again = ""
        if (!copying) file.clear()
    }

    private companion object {
        const val CHOOSING = "choosing"
    }
}

/** Chooses the password of a new backup file and saves the file. */
@Composable
fun MakeBackupScreen(app: AppModel, nav: Nav) {
    val step = viewModel { MakeStep(app, createSavedStateHandle()) }
    val view by app.view.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val typing = remember { FocusRequester() }
    val scroll = rememberScrollState()

    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), step::chosen)
    LaunchedEffect(step.ready) {
        if (!step.ready) return@LaunchedEffect
        step.asking()
        try {
            chooser.launch(app.backupName())
        } catch (_: ActivityNotFoundException) {
            step.noPlace()
        }
    }
    LaunchedEffect(step.done) { if (step.done) nav.replace(Route.BackupSaved) }
    LaunchedEffect(step.trouble) { if (step.trouble) scroll.animateScrollTo(0) }
    LaunchedEffect(Unit) { if (!step.busy && step.password.isEmpty()) typing.requestFocus() }
    BackHandler(enabled = step.copying) {}

    val make = {
        if (step.canMake) {
            focus.clearFocus()
            step.make()
        }
    }

    AScreen(
        bar = { ABar(title = stringResource(R.string.import_backup_password), onClose = if (step.busy) null else nav::back) },
        bottom = {
            AActions {
                ABtn(
                    stringResource(if (step.busy) R.string.import_backup_locking else R.string.import_backup_run),
                    make,
                    kind = if (step.busy) ABtnKind.Tonal else ABtnKind.Main,
                    enabled = step.canMake,
                    busy = step.busy,
                    full = true,
                )
            }
        },
        snackbar = LocalMessages.current,
        scroll = scroll,
    ) {
        if (step.trouble) {
            ABanner(title = null, text = stringResource(R.string.import_backup_not_saved), tone = AkTone.Red, icon = AkIcon.Error)
        }
        AFields(Modifier.padding(top = 8.dp)) {
            val check = step.check
            AField(
                value = step.password,
                onValueChange = step::type,
                label = stringResource(R.string.import_password),
                kind = AFieldKind.NewPassword,
                hint = when {
                    check == null -> null
                    step.tooEasy -> stringResource(R.string.import_backup_longer)
                    else -> check.minLength.toInt().let { pluralStringResource(R.plurals.import_backup_least, it, it) }
                },
                strength = if (check == null || step.password.isEmpty()) null else AStrength(check.strength.toInt(), label = null),
                enabled = !step.busy,
                focusRequester = typing,
            )
            AField(
                value = step.again,
                onValueChange = step::typeAgain,
                label = stringResource(R.string.import_backup_again),
                kind = AFieldKind.NewPassword,
                placeholder = stringResource(R.string.import_backup_again_hint),
                error = if (step.differ) stringResource(R.string.import_backup_differ) else null,
                enabled = !step.busy,
                imeAction = ImeAction.Done,
                onImeAction = make,
            )
        }
        ANote(stringResource(R.string.import_backup_no_reset), icon = AkIcon.Warn, tone = AkTone.Amber)
        if (view?.holdsOwnAccount() == true) ANote(stringResource(R.string.import_backup_drive), icon = AkIcon.Warn, tone = AkTone.Amber, follows = true)
    }
}
