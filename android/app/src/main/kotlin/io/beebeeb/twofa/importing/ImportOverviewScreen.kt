package io.beebeeb.twofa.importing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ALead
import io.beebeeb.kit.AList
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ARowLine
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASkeleton
import io.beebeeb.kit.ASwitchRow
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.ImportDraft
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.RowLine
import io.beebeeb.twofa.vault.VaultClosed
import io.beebeeb.twofa.vault.VaultState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpImportRow
import uniffi.beebeeb_uniffi.OtpImportState
import uniffi.beebeeb_uniffi.OtpSource

/** What is in the export, beside what is in the vault. */
private class Contents(val rows: List<OtpImportRow>, val skipped: Int, val ours: Boolean) {
    val hasGroups = rows.any { it.group != null }
}

private class OverviewStep(private val app: AppModel) : ViewModel() {
    var draft by mutableStateOf<ImportDraft?>(null)
        private set
    var contents by mutableStateOf<Contents?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var picks by mutableStateOf<Set<UInt>>(emptySet())
        private set
    var keepGroups by mutableStateOf(true)
    var busy by mutableStateOf(false)
        private set
    var done by mutableStateOf(false)
        private set

    private var loading: Job? = null

    init {
        app.drafts.import?.let(::show)
    }

    /** Also when a link brings another export while this screen is open. */
    fun show(next: ImportDraft) {
        if (next === draft || busy) return
        draft = next
        load()
    }

    fun load() {
        val import = draft?.import ?: return
        contents = null
        failed = false
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                val ours = import.source() == OtpSource.BEEBEEB_BACKUP
                val open = app.vault.state.first { it != VaultState.Opening } is VaultState.Open || makeRoom()
                if (!open) throw VaultClosed()
                val found = app.vault.slow { Contents(import.rows(it), import.skipped().size, ours) }
                picks = found.rows.filter { it.state == OtpImportState.NEW }.mapTo(mutableSetOf()) { it.index }
                contents = found
            } catch (_: OtpException) {
                failed = true
            } catch (_: VaultClosed) {
                failed = true
            }
        }
    }

    /** The vault can't be opened. A file that opened may take its place; the unreadable one is kept beside it. */
    private suspend fun makeRoom(): Boolean {
        if (app.vault.startOver(keepOld = true)) return true
        app.vault.open()
        app.parts.endSync()
        return app.vault.state.value is VaultState.Open
    }

    fun pick(row: OtpImportRow, on: Boolean) {
        if (!busy) picks = if (on) picks + row.index else picks - row.index
    }

    fun run() {
        val rows = contents?.rows ?: return
        if (busy || picks.isEmpty()) return
        busy = true
        viewModelScope.launch {
            try {
                val left = rows.filter { it.state == OtpImportState.NEW && it.index !in picks }
                done = app.finishImport(picks.toList(), keepGroups, left)
            } finally {
                busy = false
            }
        }
    }

    override fun onCleared() {
        // The setup keys of an import that was given up do not stay in memory.
        if (app.drafts.import === draft) app.drafts.import = null
    }
}

/** What is in `drafts.import`, from another app or from a backup file. */
@Composable
fun ImportOverviewScreen(app: AppModel, nav: Nav) {
    val step = viewModel { OverviewStep(app) }
    LaunchedEffect(app.drafts.import) { app.drafts.import?.let(step::show) }
    val draft = step.draft
    if (draft == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    LaunchedEffect(step.done) { if (step.done) nav.fromCodes(Route.ImportDone) }
    // Half an import does not exist: it is written in one go, and that takes a moment.
    BackHandler(enabled = step.busy) {}

    val contents = step.contents
    val restore = contents?.ours ?: draft.restore
    val list = rememberLazyListState()
    val scrolled by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }

    AScreen(
        bar = {
            ABar(
                title = stringResource(if (restore) R.string.import_restore else R.string.import_title),
                scrolled = scrolled,
                onBack = if (step.busy) null else nav::back,
            )
        },
        bottom = if (contents == null) null else ({
            AActions {
                val count = step.picks.size
                ABtn(
                    label = when {
                        count == 0 -> stringResource(if (restore) R.string.import_run_restore_none else R.string.import_run_none)
                        else -> pluralStringResource(if (restore) R.plurals.import_run_restore else R.plurals.import_run, count, count)
                    },
                    onClick = step::run,
                    enabled = count > 0,
                    busy = step.busy,
                    full = true,
                )
            }
        }),
        snackbar = LocalMessages.current,
        scroll = null,
    ) {
        when {
            step.failed -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.weight(1f))
                AEmpty(
                    icon = AkIcon.Lock,
                    title = stringResource(R.string.import_not_opened),
                    action = { ABtn(stringResource(R.string.common_try_again), step::load, size = ABtnSize.Medium) },
                )
                Spacer(Modifier.weight(1f))
            }
            contents == null -> ASkeleton(rows = 8)
            else -> LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                item(key = "count") {
                    val count = contents.rows.size
                    AHeading(pluralStringResource(if (restore) R.plurals.import_in_backup else R.plurals.import_in_export, count, count), first = true)
                }
                itemsIndexed(contents.rows, key = { _, row -> row.index.toInt() }) { i, row ->
                    ARowLine(line = i > 0) { ExportRow(row, picked = row.index in step.picks, onPick = { step.pick(row, it) }) }
                }
                if (contents.hasGroups || contents.skipped > 0) {
                    item(key = "more") {
                        RowLine(Modifier.padding(top = 12.dp), full = true)
                        AList {
                            if (contents.hasGroups) {
                                item {
                                    ASwitchRow(
                                        stringResource(R.string.import_keep_groups),
                                        checked = step.keepGroups,
                                        onCheckedChange = { step.keepGroups = it },
                                        enabled = !step.busy,
                                    )
                                }
                            }
                            if (contents.skipped > 0) {
                                item {
                                    ARow(
                                        pluralStringResource(R.plurals.import_were_skipped, contents.skipped, contents.skipped),
                                        enabled = !step.busy,
                                        onClick = { nav.go(Route.ImportSkipped) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportRow(row: OtpImportRow, picked: Boolean, onPick: (Boolean) -> Unit) {
    val here = row.state == OtpImportState.ALREADY_HERE
    ARow(
        title = row.name(),
        // The whole row is the checkbox.
        modifier = Modifier.toggleable(value = picked, enabled = !here, role = Role.Checkbox, onValueChange = onPick),
        lead = ALead.Custom { CodeTile(row.letter, row.tone.toInt()) },
        sub = when (row.state) {
            OtpImportState.ALREADY_HERE -> stringResource(R.string.import_already_here)
            OtpImportState.IN_TRASH -> stringResource(R.string.import_in_trash)
            OtpImportState.NEW -> row.account.takeIf { it.isNotBlank() && row.service.isNotBlank() }
        },
        trailing = { Check(picked) },
        enabled = !here,
    )
}

@Composable
internal fun OtpImportRow.name(): String = service.ifBlank { account }.ifBlank { stringResource(R.string.import_no_name) }

/** The box of the kit's check row, at the end because the tile has the start. */
@Composable
private fun Check(on: Boolean) {
    val colors = Ak.colors
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.size(AkSize.icon), Alignment.Center) {
        val box = Modifier.size(20.dp)
        Box(if (on) box.background(colors.ink, shape) else box.border(1.5.dp, colors.ink3, shape), Alignment.Center) {
            if (on) AIcon(AkIcon.Check, size = 14.dp, tint = colors.onInk)
        }
    }
}
