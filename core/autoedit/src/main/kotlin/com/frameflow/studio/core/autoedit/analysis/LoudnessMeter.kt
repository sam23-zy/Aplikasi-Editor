package com.frameflow.studio.core.autoedit.analysis

import kotlin.math.log10

/**
 * How loud sound is in each 250 ms window from its start, in dBFS (the RMS of every channel's
 * samples), up to [limitUs]; silence reads as [FLOOR_DB]. Fed 16-bit interleaved samples a block
 * at a time; a short last window counts as it is.
 */
class LoudnessMeter(private val limitUs: Long = LIMIT_US) {
    private val windows = ArrayList<Float>()
    private var squares = 0.0
    private var values = 0L
    private var framesInWindow = 0L
    private var framesSeen = 0L

    /** Takes the first [count] of [samples]: [channels] to a frame, [sampleRate] frames a second. */
    fun add(samples: ShortArray, count: Int, sampleRate: Int, channels: Int) {
        if (sampleRate <= 0 || channels <= 0) return
        val windowFrames = (sampleRate * WINDOW_US / MICROS).coerceAtLeast(1)
        val limitFrames = sampleRate * limitUs / MICROS
        var i = 0
        while (i + channels <= count) {
            if (framesSeen >= limitFrames) return
            for (c in 0 until channels) {
                val v = samples[i + c] / FULL_SCALE
                squares += v * v
            }
            values += channels
            framesSeen++
            if (++framesInWindow == windowFrames) close()
            i += channels
        }
    }

    /** The windows so far, the last one even when short. */
    fun finish(): List<Float> {
        if (framesInWindow > 0) close()
        return windows.toList()
    }

    private fun close() {
        windows += dbfs(squares / values)
        squares = 0.0
        values = 0
        framesInWindow = 0
    }

    companion object {
        const val WINDOW_US = MediaAnalysis.LOUDNESS_WINDOW_US

        /** Loudness covers a video's first 10 minutes. */
        const val LIMIT_US = 600_000_000L
        const val FLOOR_DB = -100f
        private const val MICROS = 1_000_000L
        private const val FULL_SCALE = 32_768.0

        private fun dbfs(meanSquare: Double): Float =
            if (meanSquare <= 0.0) FLOOR_DB else (10 * log10(meanSquare)).toFloat().coerceAtLeast(FLOOR_DB)
    }
}
