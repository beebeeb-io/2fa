package io.beebeeb.twofa.importing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ANote
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages
import uniffi.beebeeb_uniffi.OtpSource

/** The steps for one app. */
@Composable
fun ImportHowScreen(app: AppModel, nav: Nav, source: OtpSource) {
    val opener = viewModel { FileOpener() }
    opener.Follow(nav::go)
    val pick = rememberFilePicker(app) { uri ->
        if (uri != null) opener.start { app.openFile(uri, source, restore = false) }
    }
    val pictures = source == OtpSource.GOOGLE_AUTHENTICATOR

    AScreen(
        bar = { ABar(title = stringResource(source.title), onBack = nav::back) },
        bottom = {
            AActions {
                if (pictures) {
                    ABtn(stringResource(R.string.import_scan), { nav.go(Route.Scanner(forImport = true)) }, icon = AkIcon.Scan, full = true)
                    ABtn(stringResource(R.string.import_pictures), { nav.go(Route.FromPicture(many = true)) }, kind = ABtnKind.Text, full = true)
                } else {
                    val label = stringResource(if (opener.busy) R.string.import_opening else R.string.import_choose)
                    ABtn(label, pick, busy = opener.busy, full = true)
                }
            }
        },
        snackbar = LocalMessages.current,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = AkSize.gutter, top = 8.dp, end = AkSize.gutter, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            source.steps.forEachIndexed { index, step -> StepLine(index + 1, step) }
        }
        ANote(
            stringResource(if (pictures) R.string.import_delete_pictures else R.string.import_delete_file),
            icon = AkIcon.Warn,
            tone = AkTone.Amber,
        )
    }
}

@Composable
private fun StepLine(number: Int, step: Step) {
    // The circle grows with its number.
    val circle = 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(circle).background(Ak.colors.tile, CircleShape), contentAlignment = Alignment.Center) {
            Text(number.toString(), style = Ak.type.cap.copy(fontWeight = FontWeight.SemiBold), color = Ak.colors.ink)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(step.text), style = Ak.type.body, color = Ak.colors.ink)
            if (step.more != null) Text(stringResource(step.more), style = Ak.type.sub, color = Ak.colors.sub)
        }
    }
}
