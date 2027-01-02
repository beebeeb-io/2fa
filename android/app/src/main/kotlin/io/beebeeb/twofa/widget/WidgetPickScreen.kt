package io.beebeeb.twofa.widget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABarAction
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.ACheckRow
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.ALead
import io.beebeeb.kit.AList
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASearchBar
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Order
import io.beebeeb.twofa.R
import io.beebeeb.twofa.inOrder
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.vault.CantOpen
import io.beebeeb.twofa.vault.VaultState
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.OtpKind

/**
 * The pick page (810b for the small widget, 810c for the wide one): only time-based codes, in the order of the list, favorites first.
 * The first ones are chosen already. A code that is gone does not count. Done is off when nothing is chosen.
 */
@Composable
internal fun WidgetPickScreen(
    app: AppModel,
    widgetId: Int,
    kind: WidgetKind,
    onCancel: () -> Unit,
    onFinish: (ids: List<String>) -> Unit,
    onSkip: () -> Unit,
    onClosedClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val state by app.vaultState.collectAsStateWithLifecycle()
    val phone by app.phone.collectAsStateWithLifecycle()
    val many = kind == WidgetKind.Three
    val title = stringResource(if (many) R.string.widget_pick_title_many else R.string.widget_pick_title)

    when (val now = state) {
        VaultState.Opening -> AScreen(bar = { ABar(title = title, onClose = onCancel) }, scroll = null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Ak.colors.ink)
            }
        }
        is VaultState.Closed -> PickClosed(now.why, title, app, onClosedClose)
        is VaultState.Open -> {
            val ordered = remember(now, phone?.order) {
                inOrder(now.view, phone?.order ?: Order.Own, emptyList()).all.filter { it.options.kind is OtpKind.Totp }
            }
            var chosen by remember { mutableStateOf<List<String>?>(null) }
            LaunchedEffect(now, ordered) {
                if (ordered.isEmpty()) {
                    onSkip()
                    return@LaunchedEffect
                }
                if (chosen == null) {
                    val capacity = if (many) 3 else 1
                    val raw = WidgetStore.ids(ctx, widgetId)
                    val stored = raw.filter { id -> ordered.any { it.id == id } }.take(capacity)
                    chosen = if (raw.isEmpty()) ordered.take(capacity).map { it.id } else stored
                }
            }
            val current = chosen
            if (ordered.isEmpty() || current == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Ak.colors.ink)
                }
            } else {
                PickList(ordered, current, many, title, onCancel) { onFinish(it) }
            }
        }
    }
}

@Composable
private fun PickList(
    ordered: List<OtpItem>,
    current: List<String>,
    many: Boolean,
    title: String,
    onCancel: () -> Unit,
    onDone: (List<String>) -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchLabel = stringResource(R.string.codes_search)
    val line = stringResource(if (many) R.string.widget_pick_line_many else R.string.widget_pick_line)
    // The current choice again for what it does not hold any more (a code deleted while this page was open).
    var chosen by rememberSaveable { mutableStateOf(current.filter { id -> ordered.any { it.id == id } }.take(if (many) 3 else 1)) }
    val shown = remember(ordered, query) {
        val q = query.trim()
        if (q.isEmpty()) ordered else ordered.filter { it.service.contains(q, ignoreCase = true) || it.account.contains(q, ignoreCase = true) }
    }

    BackHandler {
        if (searching) {
            searching = false
            query = ""
        } else {
            onCancel()
        }
    }

    AScreen(
        bar = {
            if (searching) {
                ASearchBar(query, { query = it }, onBack = { searching = false; query = "" }, placeholder = searchLabel)
            } else {
                ABar(
                    title = title,
                    onClose = onCancel,
                    actions = listOf(ABarAction(AkIcon.Search, searchLabel) { searching = true }),
                )
            }
        },
        bottom = {
            AActions {
                ABtn(stringResource(R.string.common_done), onClick = { onDone(chosen) }, full = true, enabled = chosen.isNotEmpty())
            }
        },
    ) {
        if (!searching) {
            Text(
                line,
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                style = Ak.type.body,
                color = Ak.colors.sub,
            )
        }
        AList {
            shown.forEach { code ->
                item {
                    val isOn = code.id in chosen
                    val off = many && !isOn && chosen.size >= 3
                    if (many) ACheckRow(
                        title = code.service,
                        checked = isOn,
                        onCheckedChange = { on ->
                            if (many) {
                                if (!on) chosen = chosen - code.id else if (chosen.size < 3) chosen = chosen + code.id
                            } else {
                                chosen = listOf(code.id)
                            }
                        },
                        sub = code.account.ifBlank { null },
                        enabled = !off,
                        lead = ALead.Custom { CodeTile(code) },
                    ) else ARow(
                        title = code.service,
                        sub = code.account.ifBlank { null },
                        lead = ALead.Custom { CodeTile(code) },
                        modifier = Modifier.semantics { selected = isOn; role = Role.RadioButton },
                        trailing = {
                            Box(Modifier.size(20.dp).border(1.5.dp, if (isOn) Ak.colors.ink else Ak.colors.ink3, CircleShape), contentAlignment = Alignment.Center) {
                                if (isOn) Box(Modifier.size(10.dp).background(Ak.colors.ink, CircleShape))
                            }
                        },
                        onClick = { chosen = listOf(code.id) },
                    )
                }
            }
        }
    }
}

/** The codes can't be opened: 115 or 117 in place of the list. Closing it after adding puts down 808e. */
@Composable
private fun PickClosed(why: CantOpen, title: String, app: AppModel, onClose: () -> Unit) {
    val (icon, head, text) = when (why) {
        CantOpen.WrongKey -> Triple(AkIcon.Lock, R.string.codes_closed_key_title, R.string.codes_closed_key_text)
        CantOpen.Damaged -> Triple(AkIcon.Note, R.string.codes_closed_damaged, null)
        CantOpen.NewerVersion -> Triple(AkIcon.Info, R.string.codes_closed_newer_title, R.string.codes_closed_newer_text)
        CantOpen.Trouble -> Triple(AkIcon.Lock, R.string.codes_closed_trouble_title, R.string.codes_closed_trouble_text)
    }
    AScreen(bar = { ABar(title = title, onClose = onClose) }, scroll = null) {
        Spacer(Modifier.weight(1f))
        AEmpty(
            icon = icon,
            title = stringResource(head),
            text = text?.let { stringResource(it) },
            action = if (why == CantOpen.Trouble) {
                { ABtn(stringResource(R.string.common_try_again), app::tryOpenAgain, size = ABtnSize.Medium) }
            } else {
                null
            },
        )
        Spacer(Modifier.weight(1f))
    }
}
