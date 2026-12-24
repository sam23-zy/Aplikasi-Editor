package com.frameflow.studio.core.autoedit.music.synth

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tan

/** A topology-preserving state-variable filter: low-, band- and high-pass at once, stable at any cutoff. */
internal class Svf {
    private var ic1 = 0.0
    private var ic2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var a3 = 0.0
    private var k = 1.0
    var low = 0f
        private set
    var band = 0f
        private set
    var high = 0f
        private set

    fun tune(cutoffHz: Double, q: Double, sampleRate: Int) {
        val g = tan(PI * cutoffHz.coerceIn(MIN_HZ, MAX_SHARE * sampleRate) / sampleRate)
        k = 1.0 / q
        a1 = 1.0 / (1.0 + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    fun process(x: Float) {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2.0 * v1 - ic1
        ic2 = 2.0 * v2 - ic2
        if (abs(ic1) < 1e-20) ic1 = 0.0
        if (abs(ic2) < 1e-20) ic2 = 0.0
        low = v2.toFloat()
        band = v1.toFloat()
        high = (x - k * v1 - v2).toFloat()
    }

    private companion object {
        const val MIN_HZ = 20.0
        const val MAX_SHARE = 0.45
    }
}

/** A one-pole low-pass. */
internal class OnePole(cutoffHz: Double, sampleRate: Int) {
    private val a = (1.0 - exp(-2 * PI * cutoffHz / sampleRate)).toFloat()
    private var y = 0f

    fun lowPass(x: Float): Float {
        y = flushed(y + a * (x - y))
        return y
    }
}

/** Takes away any constant offset: a one-pole high-pass at 5 Hz. */
internal class DcBlocker(sampleRate: Int) {
    private val r = exp(-2 * PI * CUTOFF_HZ / sampleRate).toFloat()
    private var x1 = 0f
    private var y1 = 0f

    fun process(x: Float): Float {
        val y = flushed(x - x1 + r * y1)
        x1 = x
        y1 = y
        return y
    }

    private companion object {
        const val CUTOFF_HZ = 5.0
    }
}
