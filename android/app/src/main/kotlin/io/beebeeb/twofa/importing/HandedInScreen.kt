package io.beebeeb.twofa.importing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.add.PictureReading
import io.beebeeb.twofa.add.ReadingRing
import io.beebeeb.twofa.add.ScanHold
import io.beebeeb.twofa.add.rememberPictures
import io.beebeeb.twofa.ui.LocalMessages

/** What another app shared is read here: pictures at once, a file by [FileOpener], and each goes on to its own page. */
@Composable
fun HandedInScreen(app: AppModel, nav: Nav) {
    // This page keeps what it began with: while it goes, the draft can hold what was shared after it.
    val handed = remember { app.drafts.handed }
    if (handed == null) {
        // Android ended the app in between, and what came in is kept nowhere.
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val file = handed.file
    if (file != null) {
        val opener = viewModel { FileOpener() }
        opener.Follow(nav::replace)
        var started by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (started) return@LaunchedEffect
            started = true
            opener.start { app.openFile(file, source = null, restore = false) }
        }
        AScreen(bar = { ABar(onClose = nav::back) }, snackbar = LocalMessages.current) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                if (opener.busy) ReadingRing(R.string.import_opening)
            }
        }
        return
    }

    val pictures = viewModel { PictureReading(app) }
    val hold = viewModel { ScanHold(app.drafts) }
    var read by rememberSaveable { mutableStateOf(false) }

    // The picker opens only from the button in the message, after nothing was found in what was shared.
    rememberPictures(
        app, pictures,
        many = handed.pictures.size > 1,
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
        if (read) return@LaunchedEffect
        read = true
        pictures.read(handed.pictures)
    }

    AScreen(bar = { ABar(onClose = nav::back) }, snackbar = LocalMessages.current) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            if (pictures.reading) ReadingRing()
        }
    }
}
