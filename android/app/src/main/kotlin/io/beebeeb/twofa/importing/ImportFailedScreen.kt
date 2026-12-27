package io.beebeeb.twofa.importing

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.FileTrouble
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.PickedFile
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages

private class FailedStep(val why: FileTrouble?, val file: PickedFile?) : FileOpener()

/** Why the chosen file can't be used: `drafts.failed`. */
@Composable
fun ImportFailedScreen(app: AppModel, nav: Nav) {
    val step = viewModel { FailedStep(app.drafts.failed, app.drafts.file) }
    val why = step.why
    if (why == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    step.Follow(nav::replace)
    val restore = step.file?.restore == true
    val pick = rememberFilePicker(app) { uri ->
        if (uri != null) step.start { app.openFile(uri, step.file?.source, restore) }
    }

    AScreen(
        bar = { ABar(title = stringResource(if (restore) R.string.import_restore else R.string.import_title), onBack = nav::back) },
        snackbar = LocalMessages.current,
    ) {
        Spacer(Modifier.weight(1f))
        AEmpty(
            icon = AkIcon.Note,
            title = stringResource(R.string.import_failed),
            text = stringResource(why.words),
            action = {
                val label = stringResource(if (step.busy) R.string.import_opening else R.string.common_try_again)
                ABtn(label, pick, size = ABtnSize.Medium, busy = step.busy)
            },
        )
        Spacer(Modifier.weight(1f))
    }
}
