package io.beebeeb.twofa.add

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.beebeeb.kit.ALead
import io.beebeeb.kit.AList
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ASheet
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route

/** The five ways to add. Empties the drafts before it goes on. */
@Composable
fun AddSheet(app: AppModel, nav: Nav, onDismiss: () -> Unit) {
    WarmCamera()
    val go = { route: Route ->
        onDismiss()
        app.drafts.clear()
        nav.go(route)
    }
    ASheet(onDismiss = onDismiss, title = stringResource(R.string.codes_add_title)) {
        AList {
            item { ARow(stringResource(R.string.codes_add_scan), lead = ALead.Icon(AkIcon.Scan), onClick = { go(Route.Scanner()) }) }
            item { ARow(stringResource(R.string.codes_add_picture), lead = ALead.Icon(AkIcon.Photo), onClick = { go(Route.FromPicture()) }) }
            item { ARow(stringResource(R.string.codes_add_key), lead = ALead.Icon(AkIcon.Keyboard), onClick = { go(Route.EnterKey) }) }
            item { ARow(stringResource(R.string.codes_add_import), lead = ALead.Icon(AkIcon.Import), onClick = { go(Route.ImportFrom) }) }
            item { ARow(stringResource(R.string.codes_add_restore), lead = ALead.Icon(AkIcon.Restore), onClick = { go(Route.Restore) }) }
        }
    }
}
