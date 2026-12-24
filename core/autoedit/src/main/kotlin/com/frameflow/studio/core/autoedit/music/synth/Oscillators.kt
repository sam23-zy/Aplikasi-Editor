package com.frameflow.studio.core.autoedit.music.synth

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/** A sine table read with linear interpolation; phases are in cycles. */
internal object SineTable {
    private const val SIZE = 4_096
    private val table = FloatArray(SIZE + 1) { sin(2 * PI * it / SIZE).toFloat() }

    fun at(phase: Double): Float {
        val p = phase - floor(phase)
        val x = p * SIZE
        val i = x.toInt().coerceAtMost(SIZE - 1)
        val f = (x - i).toFloat()
        return table[i] + (table[i + 1] - table[i]) * f
    }
}

/** PolyBLEP's correction near a discontinuity at phase 0, for a step of [dt] cycles per sample. */
internal fun polyBlep(t: Double, dt: Double): Double = when {
    t < dt -> {
        val x = t / dt
        x + x - x * x - 1.0
    }
    t > 1.0 - dt -> {
        val x = (t - 1.0) / dt
        x * x + x + x + 1.0
    }
    else -> 0.0
}

/** A band-limited sawtooth starting at [phase] (cycles). */
internal class Saw(private var phase: Double) {
    fun next(step: Double): Float {
        val t = phase
        val value = 2.0 * t - 1.0 - polyBlep(t, step)
        phase += step
        if (phase >= 1.0) phase -= 1.0
        return value.toFloat()
    }
}

/** A band-limited pulse wave, high for [width] of each cycle. */
internal class Pulse(private val width: Double) {
    private var phase = 0.0

    fun next(step: Double): Float {
        val t = phase
        var value = if (t < width) 1.0 else -1.0
        value += polyBlep(t, step)
        value -= polyBlep((t - width + 1.0) % 1.0, step)
        phase += step
        if (phase >= 1.0) phase -= 1.0
        return value.toFloat()
    }
}
