package com.frameflow.studio.core.autoedit.beat

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * How strongly new sound starts in each 10 ms frame: [strength] over the spectrum up to 8 kHz
 * (with its 0.5 s running mean taken away, never below 0) and [lowBand] below 150 Hz, where the
 * kick drum lives. Frame `i` sits at [timeUs]`(i)`.
 */
class OnsetEnvelope(
    val framesPerSecond: Double,
    val strength: FloatArray,
    val lowBand: FloatArray,
    private val offsetUs: Double = 0.0,
) {
    fun timeUs(frame: Int): Long = (offsetUs + frame * 1_000_000.0 / framesPerSecond).roundToLong()
}

/**
 * Builds an [OnsetEnvelope] from mono samples at [sampleRate], fed in any number of pieces: only
 * one window of samples and the envelope itself are kept, so hours of sound cost little memory.
 */
class OnsetEnvelopeBuilder(private val sampleRate: Int) {
    private val hop = (sampleRate / FRAMES_PER_SECOND).roundToInt().coerceAtLeast(1)
    private val ring = FloatArray(WINDOW)
    private val re = FloatArray(WINDOW)
    private val im = FloatArray(WINDOW)
    private val previous = FloatArray(WINDOW / 2 + 1)
    private var hasPrevious = false
    private var received = 0L
    private var nextFrameEnd = WINDOW.toLong()
    private val topBin = min(WINDOW / 2, (MAX_HZ * WINDOW / sampleRate).toInt())
    private val lowBins = (LOW_HZ * WINDOW / sampleRate).let { if (it == it.toInt().toDouble()) it.toInt() - 1 else it.toInt() }
    private var strength = FloatArray(INITIAL_FRAMES)
    private var lowBand = FloatArray(INITIAL_FRAMES)
    private var frames = 0

    init {
        require(sampleRate > 0) { "A sample rate is positive" }
    }

    fun accept(mono: FloatArray, count: Int = mono.size) {
        for (i in 0 until count) {
            ring[(received % WINDOW).toInt()] = mono[i]
            received++
            if (received == nextFrameEnd) {
                frame()
                nextFrameEnd += hop
            }
        }
    }

    fun finish(): OnsetEnvelope {
        val fps = sampleRate.toDouble() / hop
        val raw = strength.copyOf(frames)
        val reach = (fps * MEAN_SECONDS / 2).roundToInt()
        val prefix = DoubleArray(frames + 1)
        for (i in 0 until frames) prefix[i + 1] = prefix[i] + raw[i]
        val processed = FloatArray(frames) { i ->
            val from = max(0, i - reach)
            val to = min(frames, i + reach + 1)
            val mean = (prefix[to] - prefix[from]) / (to - from)
            max(0.0, raw[i] - mean).toFloat()
        }
        return OnsetEnvelope(fps, processed, lowBand.copyOf(frames), offsetUs = FRAME_OFFSET * 1_000_000.0 / sampleRate)
    }

    private fun frame() {
        val start = received - WINDOW
        for (n in 0 until WINDOW) {
            re[n] = ring[((start + n) % WINDOW).toInt()] * HANN[n]
            im[n] = 0f
        }
        Fft.forward(re, im)
        var flux = 0f
        var lowFlux = 0f
        for (k in 1..topBin) {
            val magnitude = sqrt(re[k] * re[k] + im[k] * im[k]) / (WINDOW / 2)
            val level = ln(1f + COMPRESSION * magnitude)
            if (hasPrevious) {
                val rise = level - previous[k]
                if (rise > 0f) {
                    flux += rise
                    if (k <= lowBins) lowFlux += rise
                }
            }
            previous[k] = level
        }
        hasPrevious = true
        if (frames == strength.size) {
            strength = strength.copyOf(frames * 2)
            lowBand = lowBand.copyOf(frames * 2)
        }
        strength[frames] = flux
        lowBand[frames] = lowFlux
        frames++
    }

    private companion object {
        const val WINDOW = 1024
        const val FRAMES_PER_SECOND = 100.0
        const val MAX_HZ = 8_000.0
        const val LOW_HZ = 150.0
        const val COMPRESSION = 1_000f
        const val MEAN_SECONDS = 0.5
        const val INITIAL_FRAMES = 1_024

        /** Where in its window a frame's onset is heard; the click tests pin it. */
        const val FRAME_OFFSET = WINDOW / 2

        val HANN = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2 * PI * it / WINDOW)).toFloat() }
    }
}
