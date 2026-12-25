package com.frameflow.studio.core.ai.cloud.photo

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The piece of the photo sent to be erased: [rect] of the upright photo, sent at [scale] of its
 * size, as [sentWidth] × [sentHeight] pixels (within the pixel and shape limits).
 */
data class TilePlan(val rect: PixelRect, val scale: Float) {
    val sentWidth: Int
    val sentHeight: Int

    init {
        var w = max(1, (rect.width * scale).toInt())
        var h = max(1, (rect.height * scale).toInt())
        // Scaling can tip the shape just past the limit, or the size just over it: trim the long side.
        while (w > h * EraseTile.MAX_ASPECT || (w >= h && w.toLong() * h > EraseTile.MAX_PIXELS)) w--
        while (h > w * EraseTile.MAX_ASPECT || h.toLong() * w > EraseTile.MAX_PIXELS) h--
        sentWidth = w
        sentHeight = h
    }
}

/** Where to cut the piece sent to Stability's Erase: its limits are 9.4 MP, 64 px a side and 2.5 : 1. */
object EraseTile {
    const val MAX_PIXELS = 9_437_184
    const val MIN_SIDE = 64
    const val MAX_ASPECT = 2.5f
    private const val MIN_MARGIN = 64
    private const val MARGIN_SHARE = 0.25

    /**
     * The piece of a [photoWidth] × [photoHeight] upright photo around [brushed]: a margin of a
     * quarter of the brushed area's long side (at least 64 px) for the service to see around it,
     * widened to 2.5 : 1 and to 64 px a side. Null when the photo is too narrow or too small for that.
     */
    fun plan(photoWidth: Int, photoHeight: Int, brushed: PixelRect): TilePlan? {
        if (brushed.width <= 0 || brushed.height <= 0) return null
        val margin = max(MIN_MARGIN, (MARGIN_SHARE * max(brushed.width, brushed.height)).roundToInt())
        var left = max(0, brushed.left - margin)
        var top = max(0, brushed.top - margin)
        var right = min(photoWidth, brushed.right + margin)
        var bottom = min(photoHeight, brushed.bottom + margin)
        if (right <= left || bottom <= top) return null

        val shortest = ceil(max(right - left, bottom - top) / MAX_ASPECT.toDouble()).toInt()
        if (right - left < shortest) {
            val (l, r) = grown(left, right, shortest, photoWidth) ?: return null
            left = l
            right = r
        } else if (bottom - top < shortest) {
            val (t, b) = grown(top, bottom, shortest, photoHeight) ?: return null
            top = t
            bottom = b
        }
        if (right - left < MIN_SIDE) {
            val (l, r) = grown(left, right, MIN_SIDE, photoWidth) ?: return null
            left = l
            right = r
        }
        if (bottom - top < MIN_SIDE) {
            val (t, b) = grown(top, bottom, MIN_SIDE, photoHeight) ?: return null
            top = t
            bottom = b
        }

        val exact = sqrt(MAX_PIXELS.toDouble() / ((right - left).toDouble() * (bottom - top)))
        var scale = exact.toFloat()
        if (scale.toDouble() > exact) scale = Math.nextDown(scale)
        return TilePlan(PixelRect(left, top, right, bottom), min(1f, scale))
    }

    /** [start] until [end] grown to [size] around its middle, moved to stay within 0 until [limit]; null when [limit] is less. */
    private fun grown(start: Int, end: Int, size: Int, limit: Int): Pair<Int, Int>? {
        if (limit < size) return null
        val extra = size - (end - start)
        var from = start - extra / 2
        var to = end + (extra - extra / 2)
        if (from < 0) {
            to -= from
            from = 0
        }
        if (to > limit) {
            from -= to - limit
            to = limit
        }
        return from to to
    }
}
