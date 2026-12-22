package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.media.render.GainRamp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * How loud a piece of sound plays over its time: [volume] times each ramp's factor. A rising ramp
 * is silent before it, follows sin(π/2·x) across it and is full after it; a falling ramp is full
 * before it, follows cos(π/2·x) across it and is silent after it. The two shapes are equal-power,
 * so a crossfade made of one of each keeps the loudness steady. Times are relative to the piece.
 */
data class GainCurve(val volume: Float, val ramps: List<GainRamp>) {

    fun gainAt(timeUs: Long): Float {
        var gain = volume
        for (ramp in ramps) {
            if (gain == 0f) return 0f
            gain *= ramp.factorAt(timeUs)
        }
        return gain
    }

    /**
     * The time until which the gain stays exactly 1 from [fromUs] on ([Long.MAX_VALUE]: for good),
     * or null when it is not 1 at [fromUs] or would change straight away.
     */
    fun isUnity(fromUs: Long): Long? {
        if (volume != 1f) return null
        var untilUs = Long.MAX_VALUE
        for (ramp in ramps) {
            if (ramp.rising) {
                if (fromUs < ramp.endUs) return null
            } else {
                if (fromUs >= ramp.startUs) return null
                untilUs = minOf(untilUs, ramp.startUs)
            }
        }
        return untilUs
    }

    private val GainRamp.endUs: Long get() = startUs + durationUs

    private fun GainRamp.factorAt(timeUs: Long): Float {
        val x = when {
            timeUs < startUs -> return if (rising) 0f else 1f
            timeUs >= endUs -> return if (rising) 1f else 0f
            else -> (timeUs - startUs).toDouble() / durationUs
        }
        return (if (rising) sin(PI / 2 * x) else cos(PI / 2 * x)).toFloat()
    }
}
