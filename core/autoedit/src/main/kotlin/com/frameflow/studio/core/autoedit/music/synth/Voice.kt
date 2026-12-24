package com.frameflow.studio.core.autoedit.music.synth

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/** One sounding note: it adds itself into a block and says when it has fallen silent for good. */
internal interface Voice {
    /** Adds the next [count] samples into [left] and [right] from [from]; false once the voice is over. */
    fun render(left: FloatArray, right: FloatArray, from: Int, count: Int): Boolean
}

internal fun frequencyOf(pitch: Int): Double = 440.0 * 2.0.pow((pitch - 69) / 12.0)

/** The left and right gains that place a sound at [pan] (-1 left .. 1 right) with constant power. */
internal fun panGains(pan: Float): Pair<Float, Float> {
    val angle = (pan.coerceIn(-1f, 1f) + 1f) * PI / 4
    return cos(angle).toFloat() to sin(angle).toFloat()
}

/** The per-sample factor that decays a level by e every [seconds]. */
internal fun decayPerSample(seconds: Double, sampleRate: Int): Double = exp(-1.0 / (seconds * sampleRate))

/** The per-sample factor that decays a level by 60 dB in [seconds]. */
internal fun t60PerSample(seconds: Double, sampleRate: Int): Double = exp(ln(1e-3) / (seconds * sampleRate))

/** Frames for a level that decays by e every [seconds] to fall 60 dB. */
internal fun framesToSilence(seconds: Double, sampleRate: Int): Int = (seconds * sampleRate * -ln(1e-3)).toInt() + 1

/** Zero for values too small to hear, so feedback loops never crawl through subnormal numbers. */
internal fun flushed(x: Float): Float = if (abs(x) < 1e-20f) 0f else x
