package io.beebeeb.twofa.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.roundToInt

/** The tile of a code on the home screen: its letter on its colour, the same colours as in the list. A picture, so the launcher's app only gets pixels. */
internal object WidgetPictures {
    private val lightSolid = longArrayOf(
        0xFF0060C1, 0xFF00747F, 0xFF007834, 0xFF526F00, 0xFFA15000, 0xFFBE222A, 0xFFAA167D, 0xFF763EBD,
    ).map { it.toInt() }.toIntArray()

    private val lightTint = longArrayOf(
        0xFFDAEDFF, 0xFFD0F3F5, 0xFFDBF2DF, 0xFFE6EFD8, 0xFFFEE6D4, 0xFFFFE2DE, 0xFFFFE1F1, 0xFFEFE6FF,
    ).map { it.toInt() }.toIntArray()

    private val darkSolid = longArrayOf(
        0xFF6BADFF, 0xFF24C1C9, 0xFF5AC576, 0xFF97BA4F, 0xFFF19A4B, 0xFFFF7E76, 0xFFF37AC3, 0xFFBA93FB,
    ).map { it.toInt() }.toIntArray()

    private val darkTint = longArrayOf(
        0xFF1C2C41, 0xFF103133, 0xFF18321E, 0xFF262F15, 0xFF3C2613, 0xFF41211E, 0xFF3D2131, 0xFF2F2640,
    ).map { it.toInt() }.toIntArray()

    fun tile(ctx: Context, letter: String, tone: Int, sizeDp: Int): Bitmap {
        val density = ctx.resources.displayMetrics.density
        val px = (sizeDp * density).roundToInt().coerceAtLeast(1)
        val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val solid = if (night) darkSolid else lightSolid
        val tint = if (night) darkTint else lightTint
        val which = (tone - 1).mod(solid.size)
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = tint[which]
        val radius = when {
            sizeDp >= 56 -> 16f
            sizeDp >= 40 -> 10f
            else -> 8f
        } * density
        canvas.drawRoundRect(0f, 0f, px.toFloat(), px.toFloat(), radius, radius, paint)
        paint.color = solid[which]
        paint.textSize = px * 0.4f
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        val metrics = paint.fontMetrics
        val baseline = px / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(letter.take(1), px / 2f, baseline, paint)
        return bitmap
    }
}
