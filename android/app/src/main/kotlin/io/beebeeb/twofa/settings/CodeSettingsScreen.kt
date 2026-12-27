package io.beebeeb.twofa.settings

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ARadioRow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASwitchRow
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.Order
import io.beebeeb.twofa.PhoneValues
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages

/** How codes are shown and copied on this phone. */
@Composable
fun CodeSettingsScreen(app: AppModel, nav: Nav) {
    val read by app.phone.collectAsStateWithLifecycle()
    val phone = read ?: PhoneValues()
    AScreen(bar = { ABar(title = stringResource(R.string.settings_codes), onBack = nav::back) }, snackbar = LocalMessages.current) {
        AGroup(first = true) {
            item { ASwitchRow(stringResource(R.string.settings_hide_codes), phone.hideCodes, { on -> app.choose { setHideCodes(on) } }) }
            item { ASwitchRow(stringResource(R.string.settings_show_next), phone.showNext, { on -> app.choose { setShowNext(on) } }) }
            item { ASwitchRow(stringResource(R.string.settings_copy_next), phone.copyNext, { on -> app.choose { setCopyNext(on) } }) }
        }
        AGroup(
            modifier = Modifier.selectableGroup(),
            title = stringResource(R.string.settings_order),
            footer = stringResource(R.string.settings_clipboard),
        ) {
            item { ARadioRow(stringResource(R.string.settings_order_own), phone.order == Order.Own, { app.choose { setOrder(Order.Own) } }) }
            item { ARadioRow(stringResource(R.string.settings_order_name), phone.order == Order.Name, { app.choose { setOrder(Order.Name) } }) }
        }
    }
}
