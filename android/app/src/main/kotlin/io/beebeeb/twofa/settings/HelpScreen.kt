package io.beebeeb.twofa.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages

/** The questions. */
@Composable
fun HelpScreen(app: AppModel, nav: Nav) {
    AScreen(bar = { ABar(title = stringResource(R.string.settings_help), onBack = nav::back) }, snackbar = LocalMessages.current) {
        AGroup(first = true) {
            HelpTopic.entries.forEach { topic ->
                item { ARow(stringResource(topic.title), wrap = true, onClick = { nav.go(Route.HelpPage(topic.name)) }) }
            }
        }
    }
}
