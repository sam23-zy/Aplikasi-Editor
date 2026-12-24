package com.frameflow.studio.core.autoedit.music.synth

import kotlin.math.roundToInt

/**
 * A Schroeder–Moorer reverb: per side, four combs with damped feedback in parallel, then two
 * allpasses in series; the right side's delays are a little longer, which makes it stereo.
 */
internal class Reverb(sampleRate: Int) {
    private val scale = sampleRate / REFERENCE_RATE
    private val leftCombs = COMBS.map { Comb(scaled(it)) }
    private val rightCombs = COMBS.map { Comb(scaled(it + SPREAD)) }
    private val leftPasses = ALLPASSES.map { Allpass(scaled(it)) }
    private val rightPasses = ALLPASSES.map { Allpass(scaled(it + SPREAD)) }
    var outLeft = 0f
        private set
    var outRight = 0f
        private set

    fun process(input: Float) {
        val x = input * INPUT_GAIN
        var l = 0f
        var r = 0f
        for (comb in leftCombs) l += comb.process(x)
        for (comb in rightCombs) r += comb.process(x)
        for (pass in leftPasses) l = pass.process(l)
        for (pass in rightPasses) r = pass.process(r)
        outLeft = l
        outRight = r
    }

    private fun scaled(frames: Int) = (frames * scale).roundToInt().coerceAtLeast(1)

    private class Comb(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0
        private var store = 0f

        fun process(x: Float): Float {
            val out = buffer[index]
            store = flushed(out * (1f - DAMP) + store * DAMP)
            buffer[index] = flushed(x + store * FEEDBACK)
            index = if (index + 1 == buffer.size) 0 else index + 1
            return out
        }
    }

    private class Allpass(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0

        fun process(x: Float): Float {
            val held = buffer[index]
            buffer[index] = flushed(x + held * ALLPASS_FEEDBACK)
            index = if (index + 1 == buffer.size) 0 else index + 1
            return held - x
        }
    }

    private companion object {
        const val REFERENCE_RATE = 44_100.0
        const val INPUT_GAIN = 0.2f
        const val FEEDBACK = 0.82f
        const val DAMP = 0.3f
        const val ALLPASS_FEEDBACK = 0.5f
        const val SPREAD = 23
        val COMBS = intArrayOf(1_116, 1_188, 1_277, 1_356)
        val ALLPASSES = intArrayOf(556, 441)
    }
}
