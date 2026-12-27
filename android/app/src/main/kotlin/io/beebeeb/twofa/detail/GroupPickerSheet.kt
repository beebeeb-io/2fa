package io.beebeeb.twofa.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.AField
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ASheet
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.R
import io.beebeeb.twofa.groups.GroupNameDialog
import io.beebeeb.twofa.ui.CodeTile
import uniffi.beebeeb_uniffi.OtpItem

/** The groups, None and New group. Only answers; the caller changes the code. [selected] and the answer null: no group. [lead]: the code it is about. */
@Composable
fun GroupPickerSheet(app: AppModel, selected: String?, onPick: (groupId: String?) -> Unit, onDismiss: () -> Unit, lead: OtpItem? = null) {
    val list by app.list.collectAsStateWithLifecycle()
    var naming by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.detail_move_to_group)
    val groups = list?.groups.orEmpty()

    ASheet(
        onDismiss = onDismiss,
        title = lead?.service ?: title,
        sub = lead?.account?.ifBlank { null },
        lead = lead?.let { item -> ALead.Custom { CodeTile(item) } },
    ) {
        if (lead != null) {
            Text(
                title,
                Modifier.padding(start = AkSize.gutter, top = 4.dp, end = AkSize.gutter, bottom = 8.dp).semantics { heading() },
                style = Ak.type.sheet,
                color = Ak.colors.ink,
            )
        }
        groups.forEach { group ->
            ARow(group.name, lead = ALead.Icon(AkIcon.Folder), active = group.id == selected, onClick = { onPick(group.id) })
        }
        ARow(
            stringResource(R.string.detail_none),
            lead = ALead.Icon(AkIcon.Minus),
            active = groups.none { it.id == selected },
            onClick = { onPick(null) },
        )
        ARow(stringResource(R.string.detail_new_group), lead = ALead.Icon(AkIcon.FolderPlus), onClick = { naming = true })
    }

    if (naming) {
        GroupNameDialog(
            app = app,
            rename = null,
            onDone = {
                naming = false
                onPick(it)
            },
            onDismiss = { naming = false },
        )
    }
}

/** The group of a code between its fields, and it looks like them. Nothing is typed in it: [onClick] opens the [GroupPickerSheet]. */
@Composable
internal fun GroupField(name: String, onClick: () -> Unit) {
    val spoken = stringResource(R.string.detail_group_spoken, name)
    Box {
        AField(
            value = name,
            onValueChange = {},
            label = stringResource(R.string.detail_group),
            modifier = Modifier.focusProperties { canFocus = false }.clearAndSetSemantics { },
            trailing = { Box(Modifier.size(AkSize.touch), Alignment.Center) { AIcon(AkIcon.ChevronDown, size = 20.dp, tint = Ak.colors.ink2) } },
        )
        Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(AkSize.corner))
                .clickable(role = Role.DropdownList, onClick = onClick)
                .semantics { contentDescription = spoken },
        )
    }
}
