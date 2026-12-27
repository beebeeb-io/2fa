package io.beebeeb.twofa.codes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.beebeeb.twofa.detail.GroupPickerSheet
import io.beebeeb.twofa.ui.CodeTile
import uniffi.beebeeb_uniffi.OtpItem

/** What a person can do with one code. */
@Composable
fun CodeMenuSheet(app: AppModel, nav: Nav, item: OtpItem, onDismiss: () -> Unit) {
    var picking by rememberSaveable(item.id) { mutableStateOf(false) }
    if (picking) {
        GroupPickerSheet(
            app = app,
            selected = item.groupId,
            onPick = { groupId ->
                onDismiss()
                if (groupId != item.groupId) app.setGroup(listOf(item.id), groupId)
            },
            onDismiss = onDismiss,
            lead = item,
        )
        return
    }
    val close = { action: () -> Unit ->
        {
            onDismiss()
            action()
        }
    }
    ASheet(
        onDismiss = onDismiss,
        title = item.service,
        sub = item.account.ifBlank { null },
        lead = ALead.Custom { CodeTile(item) },
    ) {
        AList {
            item { ARow(stringResource(R.string.codes_menu_copy), lead = ALead.Icon(AkIcon.Copy), onClick = close { app.tap(item) }) }
            item {
                ARow(
                    stringResource(if (item.favorite) R.string.codes_menu_unfavorite else R.string.codes_menu_favorite),
                    lead = ALead.Icon(AkIcon.Star),
                    onClick = close { app.setFavorite(listOf(item.id), !item.favorite) },
                )
            }
            item { ARow(stringResource(R.string.codes_menu_group), lead = ALead.Icon(AkIcon.Move), onClick = { picking = true }) }
            item { ARow(stringResource(R.string.common_edit), lead = ALead.Icon(AkIcon.Edit), onClick = close { nav.go(Route.EditCode(item.id)) }) }
            item { ARow(stringResource(R.string.codes_menu_details), lead = ALead.Icon(AkIcon.Info), onClick = close { nav.go(Route.Details(item.id)) }) }
            item {
                ARow(
                    stringResource(R.string.codes_menu_trash),
                    lead = ALead.Icon(AkIcon.Trash),
                    danger = true,
                    onClick = close { app.moveToTrash(listOf(item.id)) },
                )
            }
        }
    }
}
