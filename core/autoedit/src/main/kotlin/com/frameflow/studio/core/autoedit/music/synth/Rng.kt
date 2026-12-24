package com.frameflow.studio.core.autoedit.music.synth

/** SplitMix64: a small seeded generator, so the same seed always gives the same numbers on every device. */
internal class Rng(seed: Long) {
    private var state = seed

    fun nextLong(): Long {
        state += GOLDEN
        var z = state
        z = (z xor (z ushr 30)) * MIX_1
        z = (z xor (z ushr 27)) * MIX_2
        return z xor (z ushr 31)
    }

    /** In 0 until 1. */
    fun nextFloat(): Float = (nextLong() ushr 40).toFloat() / (1 shl 24)

    /** In -1 until 1. */
    fun nextSigned(): Float = nextFloat() * 2f - 1f

    /** In 0 until 1. */
    fun nextDouble(): Double = (nextLong() ushr 11).toDouble() / (1L shl 53)

    /** In 0 until [bound]. */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "A bound is positive" }
        return ((nextLong() ushr 1) % bound).toInt()
    }

    private companion object {
        const val GOLDEN = -0x61c8864680b583ebL
        const val MIX_1 = -0x40a7b892e31b1a47L
        const val MIX_2 = -0x6b2fb644ecceee15L
    }
}
