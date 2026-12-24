package com.frameflow.studio.core.autoedit.music.synth

/**
 * A ping-pong echo of [delayFrames]: each repeat crosses to the other side, 0.35 as loud and a
 * little darker than the one before.
 */
internal class TempoDelay(delayFrames: Int, sampleRate: Int) {
    private val left = FloatArray(delayFrames.coerceAtLeast(1))
    private val right = FloatArray(delayFrames.coerceAtLeast(1))
    private val darkenLeft = OnePole(DARKEN_HZ, sampleRate)
    private val darkenRight = OnePole(DARKEN_HZ, sampleRate)
    private var index = 0
    var outLeft = 0f
        private set
    var outRight = 0f
        private set

    fun process(inLeft: Float, inRight: Float) {
        val l = left[index]
        val r = right[index]
        left[index] = flushed(inLeft + FEEDBACK * darkenRight.lowPass(r))
        right[index] = flushed(inRight + FEEDBACK * darkenLeft.lowPass(l))
        index = if (index + 1 == left.size) 0 else index + 1
        outLeft = l
        outRight = r
    }

    private companion object {
        const val FEEDBACK = 0.35f
        const val DARKEN_HZ = 3_500.0
    }
}
