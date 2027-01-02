package io.beebeeb.twofa.importing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.ALead
import io.beebeeb.kit.AList
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.CodeTile
import io.beebeeb.twofa.ui.LocalMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.beebeeb_uniffi.OtpSource
import uniffi.beebeeb_uniffi.otpImportSources

/** The apps whose codes can come along. */
@Composable
fun ImportFromScreen(app: AppModel, nav: Nav) {
    val sources by produceState(emptyList<OtpSource>()) { value = withContext(Dispatchers.IO) { otpImportSources() } }

    // Back here means that an earlier file was given up. Only once this screen is really on top: a back gesture that is not finished shows it
    // too. Nothing but the file goes: a link from another app may be waiting with a draft of its own.
    LifecycleResumeEffect(Unit) {
        app.drafts.dropFile()
        onPauseOrDispose { }
    }

    AScreen(bar = { ABar(title = stringResource(R.string.import_from), onBack = nav::back) }, snackbar = LocalMessages.current) {
        AList {
            sources.take(7).forEach { source ->
                item { SourceRow(source, nav) }
            }
        }
        if (sources.size > 7) {
            AHeading(stringResource(R.string.import_more))
            AList {
                sources.drop(7).forEach { source ->
                    item { SourceRow(source, nav) }
                }
            }
        }
    }
}

@Composable
private fun SourceRow(source: OtpSource, nav: Nav) {
    val (letter, tone) = source.tile
    ARow(
        title = stringResource(source.title),
        lead = ALead.Custom { CodeTile(letter, tone) },
        sub = if (source == OtpSource.PLAIN_LINKS) stringResource(R.string.import_links_kind) else null,
        onClick = { nav.go(if (source == OtpSource.BEEBEEB_BACKUP) Route.Restore else Route.ImportHow(source.name)) },
    )
}
