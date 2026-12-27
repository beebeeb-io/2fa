package io.beebeeb.twofa.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ATile
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.settings.moment
import io.beebeeb.twofa.settings.rememberSlowNow
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberProof
import uniffi.beebeeb_uniffi.OtpBackupState

/** The backup file: how old it is, making one and putting one back. */
@Composable
fun BackupScreen(app: AppModel, nav: Nav) {
    val view by app.view.collectAsStateWithLifecycle()
    val backup = view?.backup
    val proof = rememberProof(app)

    AScreen(
        bar = { ABar(title = stringResource(R.string.import_backup), onBack = nav::back) },
        snackbar = LocalMessages.current,
    ) {
        Text(
            stringResource(R.string.import_backup_about),
            Modifier.padding(horizontal = AkSize.gutter, vertical = 8.dp),
            style = Ak.type.body,
            color = Ak.colors.ink2,
        )
        if (backup != null) LastBackup(backup)
        val make = stringResource(R.string.import_backup_make)
        ABtn(
            make,
            onClick = { proof.ask(make) { nav.go(Route.MakeBackup) } },
            modifier = Modifier.padding(start = AkSize.gutter, top = 8.dp, end = AkSize.gutter),
            enabled = backup != null && backup.codes > 0u,
            full = true,
        )
        AGroup {
            item {
                ARow(stringResource(R.string.import_backup_restore), lead = ALead.Tile(AkIcon.Restore), onClick = { nav.go(Route.Restore) })
            }
        }
    }
}

@Composable
private fun LastBackup(backup: OtpBackupState) {
    val last = backup.lastSavedMs
    val changed = backup.changedSince.toInt()
    val now = rememberSlowNow()
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = AkSize.gutter, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ATile(AkIcon.File)
        Column(Modifier.weight(1f)) {
            Text(
                if (last == null) stringResource(R.string.import_backup_none) else stringResource(R.string.import_backup_last, moment(last, now.longValue, justNow = false)),
                style = Ak.type.head,
                color = Ak.colors.ink,
            )
            if (last != null && changed > 0) {
                Text(pluralStringResource(R.plurals.import_backup_changed, changed, changed), style = Ak.type.sub, color = Ak.colors.sub)
            }
        }
    }
}
