package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.frameflow.studio.core.media.thumbnail.MediaBitmaps
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/** Reads pictures upright and small enough for the phone's models to look at. */
class UprightPictures @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val decoder = PhotoDecoder(context)

    /**
     * The picture at [uri] in ARGB_8888, turned by [rotationDegrees] (a multiple of 90) and with
     * its long side at most [maxLongSide]; null when it cannot be read.
     */
    fun decode(uri: String, rotationDegrees: Int, maxLongSide: Int): Bitmap? {
        require(maxLongSide > 0) { "maxLongSide must be positive" }
        val stored = decoder.bounds(uri) ?: return null
        val longSide = max(stored.width, stored.height)
        var sample = 1
        while (longSide / (sample * 2) >= maxLongSide) sample *= 2
        val decoded = decoder.decode(uri, sample) ?: return null
        return try {
            upright(decoded, rotationDegrees, maxLongSide)
        } catch (e: RuntimeException) {
            decoded.recycle()
            null
        }
    }

    /** The turn the picture at [uri] is stored with (its EXIF orientation), or 0 when it has none or cannot be read. */
    fun rotationOf(uri: String): Int = try {
        MediaBitmaps.photoRotation(context, uri.toUri())
    } catch (_: RuntimeException) {
        // A uri that can no longer be opened, such as one whose access was taken back.
        0
    }

    private fun upright(bitmap: Bitmap, rotationDegrees: Int, maxLongSide: Int): Bitmap {
        val longSide = max(bitmap.width, bitmap.height)
        val sized = if (longSide <= maxLongSide) {
            bitmap
        } else {
            val width = (bitmap.width.toLong() * maxLongSide / longSide).toInt().coerceAtLeast(1)
            val height = (bitmap.height.toLong() * maxLongSide / longSide).toInt().coerceAtLeast(1)
            bitmap.scale(width, height).also { if (it !== bitmap) bitmap.recycle() }
        }
        val turns = Math.floorMod((rotationDegrees / 90f).roundToInt(), 4)
        if (turns == 0) return sized
        val turned = Bitmap.createBitmap(sized, 0, 0, sized.width, sized.height, Matrix().apply { postRotate(turns * 90f) }, true)
        if (turned !== sized) sized.recycle()
        return turned
    }
}
