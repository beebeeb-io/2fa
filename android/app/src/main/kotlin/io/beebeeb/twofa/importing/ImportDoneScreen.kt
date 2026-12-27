package io.beebeeb.twofa.importing

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.beebeeb.kit.AActions
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ANote
import io.beebeeb.kit.AResult
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Imported
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberProof
import uniffi.beebeeb_uniffi.OtpSkipReason
import uniffi.beebeeb_uniffi.OtpSource

/** What became of the import: `drafts.imported`. */
@Composable
fun ImportDoneScreen(app: AppModel, nav: Nav) {
    // Kept while the screen slides away: by then the drafts are empty.
    val done = remember { app.drafts.imported }
    if (done == null) {
        LaunchedEffect(Unit) { nav.toCodes() }
        return
    }
    val proof = rememberProof(app)
    val close = {
        nav.toCodes()
        app.drafts.clear()
    }
    BackHandler(onBack = close)

    AScreen(
        bottom = {
            AActions {
                ABtn(stringResource(R.string.import_done_show), close, full = true)
                if (!done.restore) {
                    val make = stringResource(R.string.import_backup_make)
                    ABtn(make, { proof.ask(make) { nav.go(Route.MakeBackup) } }, kind = ABtnKind.Text)
                }
            }
        },
        snackbar = LocalMessages.current,
    ) {
        Spacer(Modifier.weight(1f))
        AResult(
            title = titleOf(done),
            tone = AkTone.Green,
            text = linesOf(done).ifEmpty { null },
            // A backup file of ours stays where it is, and there is no other app to think of.
            details = if (done.restore) null else ({ OtherApp(done, onWhich = { nav.go(Route.ImportSkipped) }) }),
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun titleOf(done: Imported): String {
    val added = done.report.added.toInt()
    val back = done.report.restored.toInt()
    return when {
        done.restore || (added == 0 && back > 0) -> pluralStringResource(R.plurals.import_done_restored, added + back, added + back)
        else -> pluralStringResource(R.plurals.import_done, added, added)
    }
}

@Composable
private fun linesOf(done: Imported): String {
    val here = done.report.alreadyHere.toInt()
    val back = if (done.restore) 0 else done.report.restored.toInt()
    val skipped = done.skipped.size
    return listOfNotNull(
        if (here > 0) pluralStringResource(R.plurals.import_done_here, here, here) else null,
        if (back > 0) pluralStringResource(R.plurals.import_done_trash, back, back) else null,
        if (skipped > 0) pluralStringResource(R.plurals.import_done_skipped, skipped, skipped) else null,
    ).joinToString("\n")
}

/** Whether the other app can go. */
@Composable
private fun OtherApp(done: Imported, onWhich: () -> Unit) {
    val onlyThere = done.skipped.count { it.reason != OtpSkipReason.DELETED_THERE } + done.left.size
    if (onlyThere == 0) {
        ANote(stringResource(R.string.import_done_try))
        return
    }
    val name = stringResource(if (done.source == OtpSource.PLAIN_LINKS) R.string.import_done_other_app else done.source.title)
    ABanner(
        title = pluralStringResource(R.plurals.import_done_keep, onlyThere, onlyThere, name),
        tone = AkTone.Amber,
        icon = AkIcon.Warn,
        action = ATextAction(stringResource(R.string.import_done_which), onClick = onWhich),
        after = stringResource(R.string.import_done_delete),
    )
}
