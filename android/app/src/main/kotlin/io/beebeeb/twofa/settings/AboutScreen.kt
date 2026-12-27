package io.beebeeb.twofa.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.BuildConfig
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages

/** What this app is, who makes it and where to read more. */
@Composable
fun AboutScreen(app: AppModel, nav: Nav) {
    val open = rememberWeb(app)
    AScreen(bar = { ABar(title = stringResource(R.string.settings_about), onBack = nav::back) }, snackbar = LocalMessages.current) {
        Column(
            Modifier.fillMaxWidth().padding(start = AkSize.gutter, top = 24.dp, end = AkSize.gutter, bottom = 4.dp).semantics(mergeDescendants = true) { },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.app_mark), contentDescription = null, Modifier.size(88.dp))
            Text(stringResource(R.string.settings_app_name), Modifier.padding(top = 16.dp), style = Ak.type.sheet, color = Ak.colors.ink, textAlign = TextAlign.Center)
            Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = Ak.type.sub, color = Ak.colors.sub, textAlign = TextAlign.Center)
        }
        AGroup {
            item { Link(AkIcon.Code, R.string.settings_source_code, external = true) { open(SOURCE) } }
            item { Link(AkIcon.Shield, R.string.settings_security, external = true) { open("$SITE/security") } }
            item { Link(AkIcon.Doc, R.string.settings_licenses) { nav.go(Route.Licenses) } }
            item { Link(AkIcon.Lock, R.string.settings_privacy, external = true) { open("$SITE/privacy") } }
            item { Link(AkIcon.Note, R.string.settings_terms, external = true) { open("$SITE/terms") } }
        }
        Text(
            stringResource(R.string.settings_made_in),
            Modifier.fillMaxWidth().padding(horizontal = AkSize.gutter, vertical = 24.dp),
            style = Ak.type.sub,
            color = Ak.colors.sub,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Link(icon: AkIcon, title: Int, external: Boolean = false, onClick: () -> Unit) =
    ARow(stringResource(title), lead = ALead.Tile(icon), external = external, onClick = onClick)

/** Opens a page in the browser of the phone. */
@Composable
internal fun rememberWeb(app: AppModel): (String) -> Unit {
    val links = LocalUriHandler.current
    return { address ->
        try {
            links.openUri(address)
        } catch (_: RuntimeException) {
            app.say(R.string.settings_no_browser)
        }
    }
}

internal const val SOURCE = "https://github.com/beebeeb-io/2fa"
private const val SITE = "https://beebeeb.io"
