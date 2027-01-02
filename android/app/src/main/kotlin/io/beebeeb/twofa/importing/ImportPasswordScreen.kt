package io.beebeeb.twofa.importing

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.AField
import io.beebeeb.kit.AFieldKind
import io.beebeeb.kit.AFields
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.FileTrouble
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.PickedFile
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.isOurBackup
import io.beebeeb.twofa.ui.LocalMessages
import uniffi.beebeeb_uniffi.OtpSource

/** What is typed stays here, in memory only, so that it is still there after the lock screen. */
private class PasswordStep(val file: PickedFile?) : FileOpener() {
    /** Our own backup, also when it was chosen under the name of another app. */
    val ours = file != null && (file.restore || file.name.endsWith(".bb2fa", ignoreCase = true) || file.isOurBackup())

    var password by mutableStateOf("")
        private set
    var wrong by mutableStateOf(false)
        private set
    var noMemory by mutableStateOf(false)
        private set

    fun type(text: String) {
        password = text
        wrong = false
        noMemory = false
    }

    fun open(app: AppModel) {
        val file = file ?: return
        if (password.isEmpty()) return
        wrong = false
        noMemory = false
        start {
            val route = app.openFile(file, password)
            when {
                route == null -> wrong = true
                // Another file helps, another password does not. The person stays where the words about it stand.
                route == Route.ImportFailed && app.drafts.failed == FileTrouble.NoMemory -> noMemory = true
                else -> return@start route
            }
            null
        }
    }

    override fun onCleared() {
        password = ""
    }
}

/** The password of an export or a backup file: opens `drafts.file`. */
@Composable
fun ImportPasswordScreen(app: AppModel, nav: Nav) {
    val step = viewModel { PasswordStep(app.drafts.file) }
    val file = step.file
    if (file == null) {
        // Android ended the app in between; the file has to be chosen again.
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    step.Follow(nav::replace)

    val ours = step.ours
    // Null: another app shared the file, and nobody said from which app it is.
    val source = if (ours) OtpSource.BEEBEEB_BACKUP else file.source
    val whose = stringResource(source?.password ?: R.string.import_password_shared)
    val focus = LocalFocusManager.current
    val typing = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!step.busy) typing.requestFocus() }
    val open = {
        // The words about too little memory stand where the keyboard is.
        if (step.password.isNotEmpty()) focus.clearFocus()
        step.open(app)
    }
    LaunchedEffect(step.wrong) { if (step.wrong) typing.requestFocus() }

    AScreen(
        bar = { ABar(title = stringResource(if (ours) R.string.import_restore else source?.title ?: R.string.import_title), onBack = nav::back) },
        bottom = {
            AActions {
                ABtn(
                    stringResource(if (step.busy) R.string.import_opening else R.string.import_open),
                    open,
                    kind = if (step.busy) ABtnKind.Tonal else ABtnKind.Main,
                    enabled = step.password.isNotEmpty(),
                    busy = step.busy,
                    full = true,
                )
            }
        },
        snackbar = LocalMessages.current,
    ) {
        if (!ours) {
            Text(
                whose,
                Modifier.padding(start = AkSize.gutter, top = 8.dp, end = AkSize.gutter, bottom = 8.dp),
                style = Ak.type.body,
                color = Ak.colors.ink2,
            )
        }
        AFields(Modifier.padding(vertical = 8.dp)) {
            AField(
                value = step.password,
                onValueChange = step::type,
                label = stringResource(R.string.import_password),
                kind = AFieldKind.Password,
                hint = if (ours) whose else null,
                error = if (step.wrong) stringResource(R.string.import_password_wrong) else null,
                enabled = !step.busy,
                imeAction = ImeAction.Go,
                onImeAction = open,
                focusRequester = typing,
            )
        }
        if (step.noMemory) ABanner(title = null, text = stringResource(R.string.import_memory), tone = AkTone.Red, icon = AkIcon.Error)
    }
}
