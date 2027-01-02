package io.beebeeb.twofa.importing

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.withResumed
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Drafts
import io.beebeeb.twofa.Route
import kotlinx.coroutines.launch

/**
 * Opening a file, as a part of the screen that asked for it. It goes on while the phone is turned and behind the lock screen, which often
 * comes up when Android's picker closes, and it ends when the person leaves the screen.
 */
internal open class FileOpener : ViewModel() {
    var busy by mutableStateOf(false)
        private set

    /** The screen that comes after, until [Follow] went there. */
    var next by mutableStateOf<Route?>(null)
        private set

    /** [work] says where to go, or null to stay. */
    fun start(work: suspend () -> Route?) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                next = work()
            } finally {
                busy = false
            }
        }
    }

    /** Goes there once the screen is the one in front. Under another one it waits, because from there it can't go anywhere. */
    @Composable
    fun Follow(go: (Route) -> Unit) {
        val screen = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(next, screen) {
            val route = next ?: return@LaunchedEffect
            screen.withResumed {
                go(route)
                next = null
            }
        }
    }
}

/** A file without a password holds setup keys that anybody can read, so it does not stay in memory. */
internal fun Drafts.dropFile() {
    file?.bytes?.fill(0)
    file = null
}

/**
 * Android's own picker, with every file in it: .2fas and .bb2fa are kinds Android does not know, and anything narrower would make them grey.
 * [onPicked] gets null when the person chose nothing.
 */
@Composable
internal fun rememberFilePicker(app: AppModel, onPicked: (Uri?) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), onPicked)
    return {
        try {
            launcher.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            // A phone from which the app for files was removed.
            app.sayFailed()
        }
    }
}
