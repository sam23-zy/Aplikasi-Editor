package com.frameflow.studio.feature.editor.stage

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.core.graphics.get
import com.frameflow.studio.core.media.effects.KeyMaths
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import kotlin.math.roundToInt

/**
 * The selected item's picture at the playhead, for the stage: an overlay's, which it frames where
 * [placement] puts it, or under Transform the main clip's. The stage draws it while the preview
 * leaves the item out, or cannot yet show it where the fingers moved it ([shown]).
 */
@Immutable
data class StageStill(
    val clipId: String,
    /** As the composition colours it, before its key and mask: the eyedropper reads this. */
    val picture: Bitmap,
    /** [picture] with the clip's key and mask applied by [KeyMaths]: the stage draws this. */
    val shownPicture: Bitmap,
    /** Where it sits at the playhead. */
    val placement: LayerPlacement,
    /** The stage draws it, as the preview leaves it out or has not drawn it where it is yet. */
    val shown: Boolean,
) {
    /** Its width over its height, as the stage fits it into the frame. */
    val aspect: Float get() = picture.width.toFloat() / picture.height.coerceAtLeast(1)

    /**
     * The colour of [picture] about point (u, v) (fractions, v down), opaque: the pixels within
     * [PICK_RADIUS] of it, averaged by how opaque each is, so one noisy pixel does not decide it.
     * Null where they are all clear.
     */
    fun colourAt(u: Float, v: Float): Int? {
        val x = (u * picture.width).toInt().coerceIn(0, picture.width - 1)
        val y = (v * picture.height).toInt().coerceIn(0, picture.height - 1)
        var red = 0L
        var green = 0L
        var blue = 0L
        var weight = 0L
        for (row in (y - PICK_RADIUS).coerceAtLeast(0)..(y + PICK_RADIUS).coerceAtMost(picture.height - 1)) {
            for (column in (x - PICK_RADIUS).coerceAtLeast(0)..(x + PICK_RADIUS).coerceAtMost(picture.width - 1)) {
                val pixel = picture[column, row]
                val alpha = (pixel ushr 24).toLong()
                red += ((pixel shr 16) and 0xFF) * alpha
                green += ((pixel shr 8) and 0xFF) * alpha
                blue += (pixel and 0xFF) * alpha
                weight += alpha
            }
        }
        if (weight == 0L) return null
        fun average(sum: Long): Int = ((sum + weight / 2) / weight).toInt()
        return (0xFF shl 24) or (average(red) shl 16) or (average(green) shl 8) or average(blue)
    }

    private companion object {
        /** The eyedropper averages a square of this many pixels each side of the one tapped. */
        const val PICK_RADIUS = 2
    }
}

/**
 * [picture] keyed and masked as the composition would, at the picture's own size: the key's
 * spill is taken out of the colour and its opacity, then the mask's, multiply the picture's own.
 * Without either it is [picture] itself.
 */
internal fun keyedAndMasked(picture: Bitmap, key: ChromaKey?, mask: LayerMask?): Bitmap {
    if (key == null && mask == null) return picture
    val width = picture.width
    val height = picture.height
    val aspect = width.toFloat() / height
    val pixels = IntArray(width * height)
    picture.getPixels(pixels, 0, width, 0, 0, width, height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val i = y * width + x
            val color = pixels[i]
            var rgb = floatArrayOf(((color shr 16) and 0xFF) / 255f, ((color shr 8) and 0xFF) / 255f, (color and 0xFF) / 255f)
            var alpha = (color ushr 24) / 255f
            if (key != null) {
                alpha *= KeyMaths.keyAlpha(rgb[0], rgb[1], rgb[2], key)
                rgb = KeyMaths.despill(rgb, key)
            }
            if (mask != null) alpha *= KeyMaths.maskAlpha((x + 0.5f) / width, (y + 0.5f) / height, aspect, mask)
            pixels[i] = (channel(alpha) shl 24) or (channel(rgb[0]) shl 16) or (channel(rgb[1]) shl 8) or channel(rgb[2])
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun channel(value: Float): Int = (value * 255f).roundToInt().coerceIn(0, 255)
