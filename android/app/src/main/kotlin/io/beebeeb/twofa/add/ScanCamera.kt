package io.beebeeb.twofa.add

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size as PixelSize
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

internal enum class CameraTrouble { None, Busy }

/** The camera behind the scanner. */
@Stable
internal class ScanCamera {
    var picture by mutableStateOf<SurfaceRequest?>(null)
        internal set

    /** Why there is no picture. */
    var trouble by mutableStateOf<CameraTrouble?>(null)
        internal set
    var hasTorch by mutableStateOf(false)
        internal set
    var torch by mutableStateOf(false)
        internal set

    internal var camera: Camera? = null
    internal var attempt by mutableIntStateOf(0)

    fun switchTorch(on: Boolean) {
        camera?.cameraControl?.enableTorch(on)
    }

    fun tryAgain() {
        trouble = null
        attempt++
    }
}

/**
 * The camera while this is on the screen and the app is in front, once [allowed]. [onText] gets the text of the QR code in sight, again for
 * every picture that has it. Pictures are looked at in memory and dropped.
 */
@Composable
internal fun rememberScanCamera(allowed: Boolean, onText: (String) -> Unit): ScanCamera {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val report by rememberUpdatedState(onText)
    val scan = remember { ScanCamera() }

    LaunchedEffect(owner, allowed, scan.attempt) {
        if (!allowed) return@LaunchedEffect
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(CodeResolution)
            .build()
        val watchState = Observer<CameraState> { now ->
            val error = now.error
            if (error == null) {
                if (now.type == CameraState.Type.OPEN) scan.trouble = null
            } else if (error.code != CameraState.ERROR_OTHER_RECOVERABLE_ERROR) {
                scan.trouble = CameraTrouble.Busy
            }
        }
        // Android turns it off by itself when the app leaves the front.
        val watchTorch = Observer<Int> { scan.torch = it == TorchState.ON }
        var provider: ProcessCameraProvider? = null
        try {
            val cameras = ProcessCameraProvider.awaitInstance(context.applicationContext)
            provider = cameras
            val which = listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA).firstOrNull { cameras.hasCamera(it) }
                ?: cameras.availableCameraInfos.firstOrNull()?.cameraSelector
            if (which == null) {
                scan.trouble = CameraTrouble.None
                return@LaunchedEffect
            }
            preview.setSurfaceProvider { scan.picture = it }
            // Back to the main thread. Nothing arrives any more once this has left the screen.
            analysis.setAnalyzer(CodeThread, CodeReader { text -> launch { report(text) } })
            val camera = cameras.bindToLifecycle(owner, which, preview, analysis)
            scan.camera = camera
            scan.hasTorch = camera.cameraInfo.hasFlashUnit()
            camera.cameraInfo.cameraState.observe(owner, watchState)
            camera.cameraInfo.torchState.observe(owner, watchTorch)
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scan.trouble = CameraTrouble.Busy
        } finally {
            scan.camera?.cameraInfo?.run {
                cameraState.removeObserver(watchState)
                torchState.removeObserver(watchTorch)
            }
            scan.camera = null
            scan.hasTorch = false
            scan.torch = false
            provider?.unbind(preview, analysis)
            analysis.clearAnalyzer()
            scan.picture = null
        }
    }
    return scan
}

/**
 * Warms up the camera while the sheet of ways to add is open, so that the picture is there as soon as the scanner slides in.
 * Only when the camera may be used already. It opens no camera, shows no light and asks nothing.
 */
@Composable
internal fun WarmCamera() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        try {
            ProcessCameraProvider.awaitInstance(context.applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The scanner says it itself.
        }
    }
}

/** Large enough to read a code on a screen at arm's length. */
private val CodeResolution = ResolutionSelector.Builder()
    .setResolutionStrategy(ResolutionStrategy(PixelSize(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
    .build()

/** One thread for the pictures, that ends by itself when there are none. */
private val CodeThread = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>()).apply { allowCoreThreadTimeOut(true) }

/** Looks for a QR code in the grey values of each picture. */
private class CodeReader(private val onText: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    private var grey = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes.firstOrNull() ?: return
            val stride = plane.rowStride
            val needed = stride * image.height
            if (grey.size != needed) grey = ByteArray(needed)
            // The last line can be shorter than the others.
            plane.buffer.rewind()
            plane.buffer.get(grey, 0, minOf(plane.buffer.remaining(), needed))
            val picture = PlanarYUVLuminanceSource(grey, stride, image.height, 0, 0, image.width, image.height, false)
            // Some screens show the code light on dark.
            (read(picture) ?: read(picture.invert()))?.let(onText)
        } catch (_: RuntimeException) {
            // A picture that cannot be read; the next one comes at once.
        } finally {
            image.close()
        }
    }

    private fun read(picture: LuminanceSource): String? = try {
        reader.decode(BinaryBitmap(HybridBinarizer(picture)), hints).text?.takeIf { it.isNotEmpty() }
    } catch (_: ReaderException) {
        null
    } finally {
        reader.reset()
    }
}
