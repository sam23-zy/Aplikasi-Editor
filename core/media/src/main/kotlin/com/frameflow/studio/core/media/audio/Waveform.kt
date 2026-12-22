package com.frameflow.studio.core.media.audio

import kotlin.math.abs

/**
 * How loud a file's sound is over time, for drawing: one peak per window of
 * 1/[peaksPerSecond] s of the media, each the loudest sample in it as 0..255.
 */
class Waveform(val peaks: ByteArray, val peaksPerSecond: Int = PEAKS_PER_SECOND) {
    init {
        require(peaksPerSecond > 0) { "peaksPerSecond must be positive" }
    }

    /** How much of the media the peaks cover. */
    val durationUs: Long get() = peaks.size * 1_000_000L / peaksPerSecond

    /** The level, 0..1, of the window holding [timeUs] of the media; 0 outside it. */
    fun levelAt(timeUs: Long): Float {
        if (timeUs < 0) return 0f
        val index = timeUs * peaksPerSecond / 1_000_000
        if (index >= peaks.size) return 0f
        return (peaks[index.toInt()].toInt() and 0xFF) / 255f
    }

    companion object {
        const val PEAKS_PER_SECOND = 50
    }
}

/**
 * The peaks of interleaved 16-bit [pcm] with [channels] channels at [sampleRate]: each window's
 * loudest sample in its loudest channel, as 0..255.
 */
fun peaksOf(pcm: ShortArray, sampleRate: Int, channels: Int): ByteArray =
    PeakAccumulator().apply { add(pcm, pcm.size, sampleRate, channels) }.finish()

/**
 * Builds peaks from blocks of sound as they are decoded, so a long file is never held whole.
 * Window k of a run in one format covers frames ⌈k·rate/pps⌉ until ⌈(k + 1)·rate/pps⌉; a change
 * of format ends the window it is in.
 */
internal class PeakAccumulator(private val peaksPerSecond: Int = Waveform.PEAKS_PER_SECOND) {
    private var peaks = ByteArray(256)
    private var size = 0
    private var sampleRate = 0
    private var channels = 0
    private var frame = 0L
    private var window = 0L
    private var windowEnd = 0L
    private var loudest = 0
    private var hasFrames = false

    /** Adds the first [count] samples of [samples], interleaved, [channels] to a frame at [sampleRate]. */
    fun add(samples: ShortArray, count: Int, sampleRate: Int, channels: Int) {
        require(sampleRate > 0 && channels > 0) { "A sound needs a rate and channels" }
        if (sampleRate != this.sampleRate || channels != this.channels) {
            endWindow()
            this.sampleRate = sampleRate
            this.channels = channels
            frame = 0
            window = 0
            windowEnd = endOf(0)
        }
        var i = 0
        while (i + channels <= count) {
            while (frame >= windowEnd) {
                endWindow()
                window++
                windowEnd = endOf(window)
            }
            for (c in 0 until channels) {
                val level = abs(samples[i + c].toInt())
                if (level > loudest) loudest = level
            }
            hasFrames = true
            i += channels
            frame++
        }
    }

    /** The peaks so far, the last window included however short. */
    fun finish(): ByteArray {
        endWindow()
        return peaks.copyOf(size)
    }

    private fun endOf(window: Long): Long = ((window + 1) * sampleRate + peaksPerSecond - 1) / peaksPerSecond

    private fun endWindow() {
        if (!hasFrames) return
        if (size == peaks.size) peaks = peaks.copyOf(size * 2)
        peaks[size++] = ((loudest * 255L + 16_383) / 32_767).coerceAtMost(255).toByte()
        loudest = 0
        hasFrames = false
    }
}
