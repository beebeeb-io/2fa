package io.beebeeb.twofa.add

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AScreen
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ui.LocalMessages

/** Android's picker for a picture, at once, and over it what is wrong with the picture. [many]: several pictures of one export. */
@Composable
fun FromPictureScreen(app: AppModel, nav: Nav, many: Boolean) {
    val pictures = viewModel { PictureReading(app) }
    val hold = viewModel { ScanHold(app.drafts) }
    var opened by rememberSaveable { mutableStateOf(false) }

    val pick = rememberPictures(
        app, pictures,
        many = many,
        onNothing = nav::back,
        onEnterKey = { nav.replace(Route.EnterKey) },
        onFound = { found ->
            val route = app.routeFor(found)
            hold.follow()
            // One part of an export: the scanner collects the rest.
            if (route == null) hold.handOver()
            nav.replace(route ?: Route.Scanner(forImport = true))
        },
    )
    LaunchedEffect(Unit) {
        if (opened) return@LaunchedEffect
        opened = true
        pick()
    }

    AScreen(bar = { ABar(onClose = nav::back) }, snackbar = LocalMessages.current) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            if (pictures.reading) ReadingRing()
        }
    }
}
