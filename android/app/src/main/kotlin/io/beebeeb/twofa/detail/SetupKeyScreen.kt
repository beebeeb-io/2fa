package io.beebeeb.twofa.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AQr
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASecureWindow
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.AkTone
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberActivity
import io.beebeeb.twofa.ui.spelled
import io.beebeeb.twofa.vault.VaultClosed
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpSetupKey

/** The setup key, as a QR code and in letters. Who comes here has proved who they are. */
@Composable
fun SetupKeyScreen(app: AppModel, nav: Nav, id: String) {
    ASecureWindow()
    val list by app.list.collectAsStateWithLifecycle()
    // Only in memory, and only while this screen is there.
    var key by remember { mutableStateOf<OtpSetupKey?>(null) }

    LaunchedEffect(id) {
        try {
            key = app.vault.read { it.setupKey(id) }
        } catch (e: OtpException) {
            app.sayFailed(e)
            nav.back()
        } catch (_: VaultClosed) {
            app.sayFailed()
            nav.back()
        }
    }

    val activity = rememberActivity()
    DisposableEffect(activity, nav) {
        val observer = LifecycleEventObserver { _, event ->
            // Turning the phone is not leaving.
            if (event == Lifecycle.Event.ON_STOP && !activity.isChangingConfigurations) {
                key = null
                nav.back()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    AScreen(
        bar = { ABar(title = stringResource(R.string.detail_key), sub = list?.find(id)?.service, onClose = nav::back) },
        snackbar = LocalMessages.current,
    ) {
        val shown = key ?: return@AScreen
        Column(
            Modifier.fillMaxWidth().padding(start = AkSize.gutter, top = 8.dp, end = AkSize.gutter, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AQr(shown.link, label = stringResource(R.string.detail_key_qr), size = QR)
            // Group by group, and letter by letter within one.
            val spoken = remember(shown) { shown.key.split(' ').joinToString(", ") { spelled(it) } }
            Text(
                shown.key,
                Modifier.widthIn(max = QR).clearAndSetSemantics { contentDescription = spoken },
                style = Ak.type.codeBox.copy(fontSize = Ak.type.title.fontSize, fontWeight = FontWeight.Medium),
                color = Ak.colors.ink,
                textAlign = TextAlign.Center,
            )
            ABtn(
                stringResource(R.string.detail_copy_key),
                onClick = { app.copySetupKey(shown.key) },
                kind = ABtnKind.Tonal,
                size = ABtnSize.Medium,
                icon = AkIcon.Copy,
            )
        }
        ABanner(null, text = stringResource(R.string.detail_key_warning), tone = AkTone.Amber, icon = AkIcon.Warn)
    }
}

private val QR = 264.dp
