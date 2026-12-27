package io.beebeeb.twofa.importing

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.ARowLine
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Drafts
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LocalMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpImportRow
import uniffi.beebeeb_uniffi.OtpSkipReason
import uniffi.beebeeb_uniffi.OtpSkipped

/** One code that did not come over: core left it out, or the person did. */
private sealed interface LeftOut {
    class Skipped(val it: OtpSkipped) : LeftOut
    class NotChosen(val row: OtpImportRow) : LeftOut
}

/** Before the import everything that is left out, afterwards what is only in the other app. */
@Composable
fun ImportSkippedScreen(app: AppModel, nav: Nav) {
    if (app.drafts.import == null && app.drafts.imported == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val rows by produceState(emptyList<LeftOut>()) { value = withContext(Dispatchers.IO) { leftOut(app.drafts) } }
    val list = rememberLazyListState()
    val scrolled by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }

    AScreen(
        bar = { ABar(title = stringResource(R.string.import_skipped), scrolled = scrolled, onBack = nav::back) },
        snackbar = LocalMessages.current,
        scroll = null,
    ) {
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            state = list,
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalAScreenEnd.current),
        ) {
            itemsIndexed(rows) { i, left -> ARowLine(line = i > 0) { LeftOutRow(left) } }
        }
    }
}

private fun leftOut(drafts: Drafts): List<LeftOut> {
    drafts.import?.let { draft -> return draft.import.skipped().map(LeftOut::Skipped) }
    val done = drafts.imported ?: return emptyList()
    // What was deleted in the other app is not missed.
    return done.skipped.filter { it.reason != OtpSkipReason.DELETED_THERE }.map(LeftOut::Skipped) + done.left.map(LeftOut::NotChosen)
}

@Composable
private fun LeftOutRow(left: LeftOut) = when (left) {
    is LeftOut.Skipped -> {
        val name = left.it.name
        ARow(
            title = name.ifBlank { stringResource(R.string.import_no_name) },
            // Core has no letter for what is not a code. The colour only has to be the same every time.
            lead = ALead.Custom { CodeTile(firstLetter(name), name.lowercase().hashCode().mod(TONES) + 1) },
            sub = stringResource(left.it.reason.words),
            wrap = true,
        )
    }
    is LeftOut.NotChosen -> ARow(
        title = left.row.name(),
        lead = ALead.Custom { CodeTile(left.row.letter, left.row.tone.toInt()) },
        sub = stringResource(R.string.import_not_chosen),
        wrap = true,
    )
}

private fun firstLetter(name: String): String {
    val at = name.indexOfFirst { it.isLetterOrDigit() }
    if (at < 0) return "?"
    // A letter outside the first plane takes two chars.
    return String(Character.toChars(name.codePointAt(at))).uppercase()
}

private const val TONES = 8
