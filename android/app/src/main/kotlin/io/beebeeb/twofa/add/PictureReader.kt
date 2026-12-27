package io.beebeeb.twofa.add

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.google.zxing.qrcode.QRCodeReader
import java.io.IOException
import kotlin.math.ceil

/** Finds the text of every QR code in a picture, on the phone. Nothing of the picture is kept. */
internal object PictureReader {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    /** Blocks. Empty when there is no QR code in it, or when it is no picture. */
    fun texts(from: ContentResolver, uri: Uri): Set<String> {
        val picture = try {
            open(from, uri)
        } catch (_: IOException) {
            return emptySet()
        } catch (_: RuntimeException) {
            // The other app took its permission back, or gave something that is no picture.
            return emptySet()
        } catch (_: OutOfMemoryError) {
            return emptySet()
        }
        try {
            // In two sizes, always: with several codes in one picture, one of them can be too small in the first and too large in the second.
            val found = LinkedHashSet<String>()
            for (size in SIZES) found += look(picture, size, degrees = 0f)
            if (found.isNotEmpty()) return found
            // A photo of a screen is often unsharp or askew: smaller takes the grain out, and a turn helps the search for the three squares.
            for ((size, degrees) in SECOND_TRY) {
                found += look(picture, size, degrees)
                if (found.isNotEmpty()) return found
            }
            return found
        } finally {
            picture.recycle()
        }
    }

    @Throws(IOException::class)
    private fun open(from: ContentResolver, uri: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(from, uri)) { decoder, info, _ ->
        // Its pixels have to be read, and that memory belongs to the graphics chip otherwise.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        decoder.setTargetSampleSize(((longest + MOST - 1) / MOST).coerceAtLeast(1))
    }

    private fun look(picture: Bitmap, size: Int, degrees: Float): Set<String> = try {
        val drawn = picture.redrawn(size, degrees)
        val pixels = IntArray(drawn.width * drawn.height)
        drawn.getPixels(pixels, 0, drawn.width, 0, 0, drawn.width, drawn.height)
        val source = RGBLuminanceSource(drawn.width, drawn.height, pixels)
        drawn.recycle()
        // Some screens show the code light on dark.
        read(source).ifEmpty { read(source.invert()) }
    } catch (_: OutOfMemoryError) {
        emptySet()
    }

    private fun read(source: LuminanceSource): Set<String> {
        for (binarizer in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
            val picture = BinaryBitmap(binarizer)
            val found = attempt { QRCodeMultiReader().decodeMultiple(picture, hints).mapNotNull { it.text } }
                ?: attempt { listOfNotNull(QRCodeReader().decode(picture, hints).text) }
            val texts = found.orEmpty().filterTo(LinkedHashSet()) { it.isNotBlank() }
            if (texts.isNotEmpty()) return texts
        }
        return emptySet()
    }

    /** Null when there is no code. A strange pattern can also make the reader stumble over its own numbers. */
    private inline fun <T> attempt(work: () -> T): T? = try {
        work()
    } catch (_: ReaderException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    /** On white, because see-through counts as black. */
    private fun Bitmap.redrawn(size: Int, degrees: Float): Bitmap {
        val scale = (size.toFloat() / maxOf(width, height)).coerceAtMost(2f)
        val move = Matrix().apply {
            postScale(scale, scale)
            postRotate(degrees)
        }
        val box = RectF(0f, 0f, width.toFloat(), height.toFloat()).also { move.mapRect(it) }
        move.postTranslate(-box.left, -box.top)
        val out = Bitmap.createBitmap(ceil(box.width()).toInt().coerceAtLeast(1), ceil(box.height()).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(this@redrawn, move, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    /** The longest side that is opened, in pixels. */
    private const val MOST = 3000
    private val SIZES = listOf(1400, MOST)
    private val SECOND_TRY = listOf(700 to 0f, 1400 to 45f, 1000 to 20f, 1000 to -20f)
}
