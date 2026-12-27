package io.beebeeb.twofa.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.beebeeb.kit.ABox
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ASheet
import io.beebeeb.kit.ATile
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.ui.rememberProof
import kotlinx.coroutines.launch

/** After the first code, once: two ways to keep a second copy. */
@Composable
fun SecondCopySheet(app: AppModel, nav: Nav, onDismiss: () -> Unit) {
    val who by app.gate.who.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    val proof = rememberProof(app)
    val make = stringResource(R.string.import_backup_make)

    val sync = {
        val person = who as? Who.SignedIn
        val before = view?.sync?.userId
        onDismiss()
        when {
            person == null -> nav.go(Route.SignIn(forCodes = true))
            // Synced with another account before: the page asks whether the codes may be on both.
            before != null && before != person.userId -> nav.go(Route.Sync)
            else -> {
                app.viewModelScope.launch { if (!app.sync.turnOn()) app.sayFailed() }
                Unit
            }
        }
    }

    ASheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.import_second),
        sub = stringResource(R.string.import_second_why),
        actions = { ABtn(stringResource(R.string.import_second_later), onDismiss, kind = ABtnKind.Text) },
    ) {
        Way(AkIcon.Sync, stringResource(R.string.import_second_sync), stringResource(R.string.import_second_sync_more), sync)
        Way(AkIcon.File, make, stringResource(R.string.import_second_file_more)) {
            proof.ask(make) {
                onDismiss()
                nav.go(Route.MakeBackup)
            }
        }
    }
}

/** One of the two choices, as a card. */
@Composable
private fun Way(icon: AkIcon, title: String, text: String, onClick: () -> Unit) {
    ABox(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ATile(icon)
            Column(Modifier.weight(1f)) {
                Text(title, style = Ak.type.head, color = Ak.colors.ink)
                Text(text, Modifier.padding(top = 2.dp), style = Ak.type.sub, color = Ak.colors.sub)
            }
        }
    }
}
