package io.beebeeb.twofa.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.ARing
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.importing.FileOpener
import io.beebeeb.twofa.importing.rememberFilePicker
import io.beebeeb.twofa.ui.LocalMessages

private class RestoreStep : FileOpener()

/** Android's own picker for a backup file. The password, the overview and the end are the screens of an import. */
@Composable
fun RestoreScreen(app: AppModel, nav: Nav) {
    val step = viewModel { RestoreStep() }
    step.Follow(nav::replace)
    // Asked once, also when Android ended the app behind the picker: its answer still comes.
    var asked by rememberSaveable { mutableStateOf(false) }
    val pick = rememberFilePicker(app) { uri ->
        if (uri == null) nav.back() else step.start { app.openFile(uri, source = null, restore = true) }
    }
    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            pick()
        }
    }

    AScreen(
        bar = { ABar(title = stringResource(R.string.import_restore), onBack = nav::back) },
        snackbar = LocalMessages.current,
    ) {
        if (step.busy) {
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(AkSize.gutter),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ARing()
                Text(stringResource(R.string.import_opening), style = Ak.type.sub, color = Ak.colors.sub, textAlign = TextAlign.Center)
            }
        } else if (asked && step.next == null) {
            Spacer(Modifier.weight(1f))
            AEmpty(
                icon = AkIcon.Restore,
                title = stringResource(R.string.import_backup_restore),
                action = { ABtn(stringResource(R.string.import_choose), pick, size = ABtnSize.Medium) },
            )
            Spacer(Modifier.weight(1f))
        }
    }
}
