package io.beebeeb.twofa.add

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.beebeeb.kit.ABar
import io.beebeeb.kit.ABanner
import io.beebeeb.kit.ABtn
import io.beebeeb.kit.ABtnKind
import io.beebeeb.kit.ABtnSize
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AIcon
import io.beebeeb.kit.ARing
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ATextAction
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.AkSize
import io.beebeeb.kit.BeebeebTheme
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.ScanParts
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.rememberActivity
import kotlinx.coroutines.delay
import uniffi.beebeeb_uniffi.OtpNotACode
import uniffi.beebeeb_uniffi.OtpScanResult

/** Every new one is another object, so that the same words stay as long as the code is in sight. */
private class Wrong(val reason: OtpNotACode)

/** The text that was given to core last. The same QR code stays in sight for many pictures. */
private class Last {
    var text = ""
    var at = 0L
}

/** The camera over the whole screen, also for an export of several QR codes. [forImport]: from the steps of Google Authenticator. */
@Composable
fun ScannerScreen(app: AppModel, nav: Nav, forImport: Boolean) {
    val pictures = viewModel { PictureReading(app) }
    val hold = viewModel { ScanHold(app.drafts) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val haptics = LocalHapticFeedback.current
    val last = remember { Last() }
    var wrong by remember { mutableStateOf<Wrong?>(null) }
    val parts = app.drafts.parts
    // An export of several QR codes: asked for, or found while scanning.
    val collects = forImport || parts != null

    LaunchedEffect(parts) { hold.follow() }
    LaunchedEffect(wrong) {
        if (wrong == null) return@LaunchedEffect
        delay(WRONG_SHOWN)
        wrong = null
    }

    fun handle(found: OtpScanResult) {
        hold.follow()
        val route = app.routeFor(found)
        when {
            route != null -> {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                nav.replace(route)
            }
            found is OtpScanResult.NotACode -> wrong = Wrong(found.reason)
            else -> {
                wrong = null
                if (found is OtpScanResult.Part) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        }
    }

    val permission = rememberCameraPermission(onNoSettings = { app.sayFailed() })
    val camera = rememberScanCamera(permission.allowed) { text ->
        val now = SystemClock.elapsedRealtime()
        // Not resumed: another screen is already sliding over this one.
        val waits = pictures.busy || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (waits || (text == last.text && now - last.at < SAME_CODE)) return@rememberScanCamera
        last.text = text
        last.at = now
        pictures.feed(text)
    }

    val enterKey = { nav.go(Route.EnterKey) }
    val live = permission.hasCamera && permission.allowed && camera.trouble == null
    // White on dark in both themes over the picture of the camera, also the messages.
    BeebeebTheme(dark = live || isSystemInDarkTheme()) {
        // Above the choice, so that the answer of the picker arrives whatever the camera does meanwhile.
        val pick = rememberPictures(app, pictures, many = collects, onNothing = {}, onEnterKey = enterKey, onFound = ::handle)
        if (live) {
            LightBarIcons()
            Scanner(camera, hintOf(wrong, parts, forImport), parts, reading = pictures.reading, onClose = nav::back) {
                if (collects) {
                    LowButton(R.string.add_from_pictures, AkIcon.Photo, pick, it)
                } else {
                    LowButton(R.string.add_from_picture, AkIcon.Photo, pick, it)
                    LowButton(R.string.add_enter_key, AkIcon.Keyboard, enterKey, it)
                }
            }
        } else {
            val said = if (parts != null) hintOf(null, parts, forImport) else null
            NoCamera(permission, camera, collects, reading = pictures.reading, said = said, onClose = nav::back, onPictures = pick, onEnterKey = enterKey)
        }
    }
}

/** In the place of the camera: why it is not there, and the ways that work without it. [said]: what the words above the frame would say. */
@Composable
private fun NoCamera(
    permission: CameraPermission,
    camera: ScanCamera,
    collects: Boolean,
    reading: Boolean,
    said: String?,
    onClose: () -> Unit,
    onPictures: () -> Unit,
    onEnterKey: () -> Unit,
) {
    val fromPictures = ATextAction(stringResource(R.string.add_from_pictures), onClick = onPictures)
    val fromKey = ATextAction(stringResource(R.string.add_enter_key), onClick = onEnterKey)
    val second = if (collects) fromPictures else fromKey
    AScreen(bar = { ABar(onClose = onClose) }, snackbar = LocalMessages.current) {
        if (said != null) ABanner(title = null, text = said, announce = true)
        if (reading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { ReadingRing() }
            return@AScreen
        }
        Spacer(Modifier.weight(1f))
        when {
            !permission.hasCamera || camera.trouble == CameraTrouble.None -> AEmpty(
                AkIcon.Camera, stringResource(R.string.add_camera_none_title),
                text = stringResource(R.string.add_camera_none_text),
                action = {
                    ABtn(stringResource(if (collects) R.string.add_from_pictures else R.string.add_from_picture), onPictures, size = ABtnSize.Medium)
                },
                second = fromKey.takeIf { !collects },
            )
            camera.trouble == CameraTrouble.Busy -> AEmpty(
                AkIcon.Camera, stringResource(R.string.add_camera_busy_title),
                text = stringResource(R.string.add_camera_busy_text),
                action = { ABtn(stringResource(R.string.common_try_again), camera::tryAgain, size = ABtnSize.Medium) },
                second = second,
            )
            else -> AEmpty(
                AkIcon.Camera, stringResource(R.string.add_camera_title),
                text = stringResource(R.string.add_camera_text),
                action = {
                    val label = if (permission.refusedForGood) R.string.add_camera_settings else R.string.add_camera_allow
                    ABtn(stringResource(label), permission.onPress, size = ABtnSize.Medium)
                },
                second = second,
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun hintOf(wrong: Wrong?, parts: ScanParts?, forImport: Boolean): String = when {
    wrong != null -> {
        val title = stringResource(titleOf(wrong.reason))
        if (wrong.reason == OtpNotACode.NEWER_EXPORT) "$title ${stringResource(R.string.add_qr_newer_text)}" else title
    }
    parts != null && parts.newExport -> stringResource(R.string.add_scan_new_export)
    parts != null -> stringResource(R.string.add_scan_parts, parts.have, parts.total)
    else -> stringResource(if (forImport) R.string.add_scan_export else R.string.add_scan_point)
}

/** [buttons] gets what each button adds to its place: an equal part beside each other, the full width under each other. */
@Composable
private fun Scanner(
    camera: ScanCamera,
    hint: String,
    parts: ScanParts?,
    reading: Boolean,
    onClose: () -> Unit,
    buttons: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Ak.colors.surface)) {
        val picture = stringResource(R.string.add_camera_picture)
        camera.picture?.let {
            CameraXViewfinder(
                surfaceRequest = it,
                modifier = Modifier.fillMaxSize().semantics { contentDescription = picture },
                // Embedded: the other way does not move along when the page slides away.
                implementationMode = ImplementationMode.EMBEDDED,
            )
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier.size(AkSize.touch).clip(CircleShape).background(shade()).clickable(role = Role.Button, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { AIcon(AkIcon.Close, label = stringResource(R.string.add_close)) }
                if (camera.hasTorch) Torch(camera.torch, camera::switchTorch)
            }
            // The words come first: on a low screen the frame gets smaller, not the other way round.
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(AkSize.gutter),
                verticalArrangement = Arrangement.aligned(BiasAlignment.Vertical(-0.2f)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Corners(Modifier.weight(1f, fill = false).widthIn(max = 280.dp).aspectRatio(1f))
                Text(
                    hint,
                    Modifier
                        .padding(top = 32.dp)
                        .background(shade(), RoundedCornerShape(AkSize.cornerSheet))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    style = Ak.type.sub,
                    color = Ak.colors.ink,
                    textAlign = TextAlign.Center,
                )
                if (parts != null && parts.total in 2..DOTS_MOST) Dots(parts)
            }
            val low = Modifier.fillMaxWidth().padding(start = AkSize.gutter, top = 8.dp, end = AkSize.gutter, bottom = 16.dp)
            if (LocalDensity.current.fontScale >= LARGE_TEXT) {
                Column(low, verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.fillMaxWidth()) }
            } else {
                Row(low, horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.weight(1f)) }
            }
        }
        if (reading) {
            Box(
                Modifier.align(Alignment.Center).background(Ak.colors.sheet, RoundedCornerShape(AkSize.cornerBlock)).padding(24.dp),
            ) { ReadingRing() }
        }
    }
}

/** Behind what stands on the picture, so that it can be read on every picture. */
@Composable
private fun shade() = Ak.colors.surface.copy(alpha = 0.7f)

@Composable
private fun Torch(on: Boolean, onSwitch: (Boolean) -> Unit) {
    val label = stringResource(R.string.add_torch)
    Box(
        Modifier
            .size(AkSize.touch)
            .clip(CircleShape)
            .background(if (on) Ak.colors.ink else shade())
            .toggleable(value = on, role = Role.Switch, onValueChange = onSwitch)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.add_torch), contentDescription = null, Modifier.size(24.dp), tint = if (on) Ak.colors.onInk else Ak.colors.ink)
    }
}

@Composable
private fun LowButton(label: Int, icon: AkIcon, onClick: () -> Unit, modifier: Modifier) =
    ABtn(stringResource(label), onClick, modifier.heightIn(min = AkSize.button), kind = ABtnKind.Tonal, size = ABtnSize.Medium, icon = icon)

/** Four corners that show where to hold the code. The camera reads the whole picture. */
@Composable
private fun Corners(modifier: Modifier) {
    val ink = Ak.colors.ink
    Canvas(modifier) {
        val line = 4.dp.toPx()
        val arm = 44.dp.toPx()
        val round = 20.dp.toPx()
        val inset = line / 2
        val corner = Path().apply {
            moveTo(inset, arm)
            lineTo(inset, round)
            arcTo(Rect(Offset(inset, inset), Offset(2 * round - inset, 2 * round - inset)), 180f, 90f, forceMoveTo = false)
            lineTo(arm, inset)
        }
        repeat(4) { turn -> rotate(turn * 90f) { drawPath(corner, ink, style = Stroke(line)) } }
    }
}

/** One dot for each QR code of the export. The words above say the same. */
@Composable
private fun Dots(parts: ScanParts) {
    val ink = Ak.colors.ink
    Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(parts.total) { place ->
            val dot = Modifier.size(12.dp)
            Box(if (place < parts.have) dot.background(ink, CircleShape) else dot.border(2.dp, ink, CircleShape))
        }
    }
}

@Composable
internal fun ReadingRing(@StringRes label: Int = R.string.add_picture_reading) {
    ARing(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 32.dp, label = stringResource(label))
}

/** The clock and the battery stand on the dark picture here, also in the light theme. */
@Composable
private fun LightBarIcons() {
    val window = rememberActivity().window
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

private class CameraPermission(val hasCamera: Boolean, val allowed: Boolean, val refusedForGood: Boolean, val onPress: () -> Unit)

private class Asked(val at: Long = 0, val couldExplain: Boolean = false)

/** [CameraPermission.onPress] asks, or opens the settings of the app when Android does not ask any more. [onNoSettings]: that page did not open. */
@Composable
private fun rememberCameraPermission(onNoSettings: () -> Unit): CameraPermission {
    val activity = rememberActivity()
    val hasCamera = remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var allowed by remember { mutableStateOf(activity.mayUseCamera()) }
    var refusedForGood by rememberSaveable { mutableStateOf(false) }
    var asked by remember { mutableStateOf(Asked()) }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        // Android does not say "never again" in so many words. It is so when it may not explain any more after it could before, or when the
        // answer comes at once, without a question on the screen.
        val atOnce = SystemClock.elapsedRealtime() - asked.at < 400
        refusedForGood = !granted && !activity.mayExplain() && (asked.couldExplain || atOnce)
    }
    // The person can come back from Settings with another answer.
    LifecycleResumeEffect(Unit) {
        allowed = activity.mayUseCamera()
        if (allowed) refusedForGood = false
        onPauseOrDispose {}
    }
    return CameraPermission(hasCamera, allowed, refusedForGood) {
        if (refusedForGood) {
            if (!activity.openAppSettings()) onNoSettings()
        } else {
            asked = Asked(SystemClock.elapsedRealtime(), activity.mayExplain())
            ask.launch(Manifest.permission.CAMERA)
        }
    }
}

private fun Context.mayUseCamera(): Boolean = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun Activity.mayExplain(): Boolean = ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)

private fun Context.openAppSettings(): Boolean = try {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    true
} catch (_: ActivityNotFoundException) {
    false
}

private const val SAME_CODE = 1_000L
private const val WRONG_SHOWN = 3_000L
private const val DOTS_MOST = 12

/** From here on the two buttons stand under each other. */
private const val LARGE_TEXT = 1.3f
