package io.beebeeb.twofa.settings

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ADialog
import io.beebeeb.kit.ADialogAction
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ARowLine
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASheet
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberProof
import uniffi.beebeeb_uniffi.OtpItem
import java.util.Locale

/** The Trash. Codes are not shown here. */
@Composable
fun TrashScreen(app: AppModel, nav: Nav) {
    val view by app.view.collectAsStateWithLifecycle()
    val trash = view?.snapshot?.trash.orEmpty()
    val proof = rememberProof(app)
    val list = rememberLazyListState()
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }

    AScreen(
        bar = {
            ABar(
                title = stringResource(R.string.settings_trash),
                scrolled = list.canScrollBackward,
                onBack = nav::back,
                textAction = if (trash.isEmpty()) {
                    null
                } else {
                    ATextAction(stringResource(R.string.settings_trash_empty_all), danger = true) { asking = trash.mapTo(ArrayList()) { it.id } }
                },
            )
        },
        snackbar = LocalMessages.current,
        scroll = null,
    ) {
        when {
            view == null -> Unit
            trash.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.weight(1f))
                AEmpty(AkIcon.Trash, stringResource(R.string.settings_trash_empty))
                Spacer(Modifier.weight(1f))
            }
            else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                item {
                    Text(
                        stringResource(R.string.settings_trash_text),
                        Modifier.padding(start = AkSize.gutter, top = 4.dp, end = AkSize.gutter, bottom = 12.dp),
                        style = Ak.type.sub,
                        color = Ak.colors.sub,
                    )
                }
                itemsIndexed(trash, key = { _, item -> item.id }) { i, item -> TrashRow(item, line = i > 0) { menuFor = item.id } }
            }
        }
    }

    trash.find { it.id == menuFor }?.let { item ->
        ASheet(
            onDismiss = { menuFor = null },
            title = item.service,
            sub = item.account.ifBlank { null },
            lead = ALead.Custom { CodeTile(item) },
        ) {
            ARow(stringResource(R.string.settings_restore), lead = ALead.Icon(AkIcon.Restore), onClick = {
                menuFor = null
                app.change { it.restore(listOf(item.id)) }
            })
            ARow(stringResource(R.string.settings_delete_forever), lead = ALead.Icon(AkIcon.Trash), danger = true, onClick = {
                menuFor = null
                asking = arrayListOf(item.id)
            })
        }
    }

    asking?.let { ids ->
        // Only what is still here: a sync can have changed something.
        val items = trash.filter { it.id in ids }
        if (items.isNotEmpty()) {
            val title = stringResource(R.string.settings_delete_proof)
            val delete = stringResource(R.string.settings_delete)
            DeleteForever(items, onDismiss = { asking = null }) {
                asking = null
                val gone = items.map { it.id }
                proof.ask(title, plainAction = delete, danger = true) { app.change { it.deleteForever(gone) } }
            }
        }
    }
}

@Composable
private fun TrashRow(item: OtpItem, line: Boolean, onMenu: () -> Unit) {
    val left = when (val days = item.trashDaysLeft?.toInt()) {
        null -> null
        0 -> stringResource(R.string.settings_less_than_a_day)
        else -> pluralStringResource(R.plurals.settings_days_left, days, days)
    }
    val account = item.account.ifBlank { null }
    // With large text the days stand under the name.
    val below = LocalDensity.current.fontScale >= 1.3f
    ARowLine(line) {
        ARow(
            title = item.service,
            lead = ALead.Custom { CodeTile(item) },
            sub = if (below) account ?: left else account,
            sub2 = if (below && account != null) left else null,
            wrap = below,
            meta = if (below) null else left,
            onMore = onMenu,
            onClick = onMenu,
        )
    }
}

@Composable
private fun DeleteForever(items: List<OtpItem>, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val names = items.map { it.service }.distinct()
    val one = items.singleOrNull()
    ADialog(
        title = if (one != null) stringResource(R.string.settings_delete_one, one.service) else pluralStringResource(R.plurals.settings_delete_count, items.size, items.size),
        onDismiss = onDismiss,
        actions = listOf(
            ADialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
            ADialogAction(stringResource(R.string.settings_delete), danger = true, onClick = onDelete),
        ),
        text = when {
            one != null -> stringResource(R.string.settings_delete_one_text, one.service)
            names.size <= 3 -> stringResource(R.string.settings_delete_few_text, ListFormatter.getInstance(Locale.ENGLISH).format(names))
            else -> stringResource(R.string.settings_delete_many_text)
        },
    )
}
