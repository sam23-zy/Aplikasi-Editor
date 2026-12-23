package com.frameflow.studio.feature.editor.color

import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.frameflow.studio.core.media.color.ColorMath
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.media.color.PreparedGrade
import com.frameflow.studio.core.model.ColorGrade
import kotlin.math.max
import kotlin.math.roundToInt

/** The pictures on the Filters panel's looks, coloured on the CPU with the same maths as the GPU. */
internal object LookThumbnails {
    /** The long side of a thumbnail, in pixels. */
    const val MAX_PX = 96

    /** [source] at most [maxPx] on its long side, coloured by [grade], whose look's table is [lut]. [source] is left as it was. */
    fun render(source: Bitmap, grade: ColorGrade, lut: Lut3d?, maxPx: Int = MAX_PX): Bitmap {
        val scale = minOf(1f, maxPx.toFloat() / max(source.width, source.height))
        val width = max(1, (source.width * scale).roundToInt())
        val height = max(1, (source.height * scale).roundToInt())
        val small = if (scale < 1f) source.scale(width, height) else source
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== source) small.recycle()

        val prepared = PreparedGrade.of(grade, lut)
        if (!prepared.isIdentity) {
            val pixel = FloatArray(3)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val i = y * width + x
                    val color = pixels[i]
                    pixel[0] = ((color shr 16) and 0xFF) / 255f
                    pixel[1] = ((color shr 8) and 0xFF) / 255f
                    pixel[2] = (color and 0xFF) / 255f
                    // Sharpening is left out: on a thumbnail, or a still the stage shows, it changes little.
                    ColorMath.apply(pixel, (x + 0.5f) / width, (y + 0.5f) / height, prepared)
                    pixels[i] = (color and 0xFF000000.toInt()) or
                        (channel(pixel[0]) shl 16) or (channel(pixel[1]) shl 8) or channel(pixel[2])
                }
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun channel(value: Float): Int = (value * 255f).roundToInt().coerceIn(0, 255)
}
