package io.beebeeb.twofa.backup

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.AResult
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages

/** The backup file is written and was read back. */
@Composable
fun BackupSavedScreen(app: AppModel, nav: Nav) {
    val view by app.view.collectAsStateWithLifecycle()

    AScreen(
        bottom = { AActions { ABtn(stringResource(R.string.common_done), nav::back, full = true) } },
        snackbar = LocalMessages.current,
    ) {
        Spacer(Modifier.weight(1f))
        AResult(
            title = stringResource(R.string.import_backup_saved),
            tone = AkTone.Green,
            text = stringResource(R.string.import_backup_remember),
            details = if (view?.holdsOwnAccount() != true) null else ({
                ABanner(title = null, text = stringResource(R.string.import_backup_drive), tone = AkTone.Amber, icon = AkIcon.Warn)
            }),
        )
        Spacer(Modifier.weight(1f))
    }
}
