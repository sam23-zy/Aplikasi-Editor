package com.frameflow.studio.core.media.edit

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The size and bitrate a reversed copy is encoded at. */
object ReverseOutput {
    const val MAX_LONG_SIDE = 3840
    const val MAX_SHORT_SIDE = 2160
    private const val MIN_BPS = 2_000_000
    private const val SMALLEST_SHARE = 8

    /**
     * [width]×[height], or the largest even size of the same shape that [supports] accepts.
     * Either way it is within 3840×2160, in either orientation. Null when nothing down to 1/8
     * of the size fits.
     */
    fun size(width: Int, height: Int, supports: (Int, Int) -> Boolean): Pair<Int, Int>? {
        if (width <= 0 || height <= 0) return null
        val long = max(width, height)
        val short = min(width, height)
        val cap = min(1.0, min(MAX_LONG_SIDE.toDouble() / long, MAX_SHORT_SIDE.toDouble() / short))
        val smallest = ceil(long / SMALLEST_SHARE.toDouble()).toInt()
        var side = even(long * cap)
        while (side >= smallest && side >= 2) {
            val other = even(side.toDouble() * short / long)
            val (w, h) = if (width >= height) side to other else other to side
            if (supports(w, h)) return w to h
            side -= 2
        }
        return null
    }

    /** At least the source's (its track bitrate, else its file size over its duration), at least 2 Mb/s, at most [encoderMaxBps]. */
    fun bitrate(trackBps: Int?, sizeBytes: Long, durationUs: Long, encoderMaxBps: Int): Int {
        val source = trackBps?.toLong()
            ?: if (sizeBytes > 0 && durationUs > 0) sizeBytes * 8 * 1_000_000 / durationUs else 0L
        return max(source, MIN_BPS.toLong()).coerceAtMost(encoderMaxBps.toLong()).toInt()
    }

    /** The even whole number nearest [x] at or below it, at least 2. */
    private fun even(x: Double): Int {
        val nearest = (x / 2).roundToInt() * 2
        return (if (nearest > x + 1e-9) nearest - 2 else nearest).coerceAtLeast(2)
    }
}
