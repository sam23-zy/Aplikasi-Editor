package com.frameflow.studio.core.ai.speech

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Mixes interleaved 16-bit sound of [channels] channels at [inputRate] down to mono and resamples
 * it to [OUTPUT_RATE], as speech recognition wants it. The filter is a windowed sinc (Blackman
 * window, [ZERO_CROSSINGS] zero crossings a side) cutting at [CUTOFF_HZ], lower in proportion when
 * the input rate is lower; sound already at [OUTPUT_RATE] passes through. Feed it with [push] and
 * end with [finish]; the samples come out the same however the input is split.
 */
class MonoResampler(private val inputRate: Int, private val channels: Int) {
    init {
        require(inputRate in MIN_INPUT_RATE..MAX_INPUT_RATE) { "Unsupported sample rate: $inputRate" }
        require(channels in 1..MAX_CHANNELS) { "Unsupported channel count: $channels" }
    }

    private val passThrough = inputRate == OUTPUT_RATE

    // Output sample n sits at input position n * inputRate / OUTPUT_RATE. Positions repeat their
    // fraction every OUTPUT_RATE / gcd steps; that many filter phases, at most MAX_PHASES.
    private val phases = minOf(OUTPUT_RATE / gcd(inputRate, OUTPUT_RATE), MAX_PHASES)
    private val halfWidth: Double
    private val firstTap: Int
    private val tapCount: Int
    private val filters: FloatArray

    init {
        val cutoffHz = if (inputRate >= OUTPUT_RATE) CUTOFF_HZ else CUTOFF_HZ * inputRate / OUTPUT_RATE
        val cutoff = cutoffHz / inputRate // cycles per input sample
        halfWidth = ZERO_CROSSINGS / (2 * cutoff)
        firstTap = -ceil(halfWidth).toInt()
        tapCount = 2 * ceil(halfWidth).toInt() + 2
        filters = FloatArray(if (passThrough) 0 else phases * tapCount)
        if (!passThrough) {
            for (phase in 0 until phases) {
                val fraction = phase.toDouble() / phases
                val weights = DoubleArray(tapCount) { tap ->
                    val distance = fraction - (firstTap + tap)
                    if (kotlin.math.abs(distance) >= halfWidth) {
                        0.0
                    } else {
                        val t = distance / halfWidth
                        val window = 0.42 + 0.5 * cos(PI * t) + 0.08 * cos(2 * PI * t)
                        val x = 2 * cutoff * distance
                        val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
                        2 * cutoff * sinc * window
                    }
                }
                // Each phase passes steady sound unchanged.
                val sum = weights.sum()
                for (tap in 0 until tapCount) filters[phase * tapCount + tap] = (weights[tap] / sum).toFloat()
            }
        }
    }

    private var buffer = FloatArray(INITIAL_BUFFER)
    private var bufferStart = 0L // the input index of buffer[0]
    private var bufferSize = 0
    private var produced = 0L
    private var pendingSum = 0
    private var pendingCount = 0
    private var finished = false

    /** Takes the first [count] samples of [samples], interleaved; returns the samples ready. */
    fun push(samples: ShortArray, count: Int): ShortArray {
        check(!finished) { "Already finished" }
        require(count in 0..samples.size)
        val frames = (pendingCount + count) / channels
        if (passThrough) {
            val out = ShortArray(frames)
            var made = 0
            mix(samples, count) { out[made++] = toShort(it) }
            return out
        }
        if (bufferSize + frames > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, bufferSize + frames))
        mix(samples, count) { buffer[bufferSize++] = it }
        return produce(availableUntil = bufferStart + bufferSize, padded = false)
    }

    /** The samples still held back, for the end of the input; an unfinished frame is dropped. */
    fun finish(): ShortArray {
        check(!finished) { "Already finished" }
        finished = true
        if (passThrough) return ShortArray(0)
        return produce(availableUntil = bufferStart + bufferSize, padded = true)
    }

    /** Averages each frame of [count] interleaved [samples] (with any frame begun last time). */
    private inline fun mix(samples: ShortArray, count: Int, emit: (Float) -> Unit) {
        for (i in 0 until count) {
            pendingSum += samples[i]
            if (++pendingCount == channels) {
                emit(pendingSum.toFloat() / channels)
                pendingSum = 0
                pendingCount = 0
            }
        }
    }

    private fun produce(availableUntil: Long, padded: Boolean): ShortArray {
        // Padded, the input ends here and is silent after; otherwise an upper bound on what is ready.
        val limit = if (padded) ceilDiv(availableUntil * OUTPUT_RATE, inputRate.toLong()) else (availableUntil + 1) * OUTPUT_RATE / inputRate + 1
        val out = ShortArray((limit - produced).coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
        var made = 0
        while (produced < limit) {
            val position = produced * inputRate
            var base = position / OUTPUT_RATE
            var phase = ((position % OUTPUT_RATE) * phases + OUTPUT_RATE / 2) / OUTPUT_RATE
            if (phase == phases.toLong()) {
                base += 1
                phase = 0
            }
            val lastNeeded = base + firstTap + tapCount - 1
            if (!padded && lastNeeded >= availableUntil) break
            var sum = 0f
            val offset = phase.toInt() * tapCount
            val first = base + firstTap - bufferStart
            if (first >= 0 && first + tapCount <= bufferSize) {
                val start = first.toInt()
                for (tap in 0 until tapCount) sum += buffer[start + tap] * filters[offset + tap]
            } else {
                // Before the start or after the end of the input: silence.
                for (tap in 0 until tapCount) {
                    val index = first + tap
                    if (index >= 0 && index < bufferSize) sum += buffer[index.toInt()] * filters[offset + tap]
                }
            }
            out[made++] = toShort(sum)
            produced++
        }
        discardUsed()
        return if (made == out.size) out else out.copyOf(made)
    }

    /** Drops input that no later output sample reaches. */
    private fun discardUsed() {
        val nextBase = produced * inputRate / OUTPUT_RATE
        val keepFrom = (nextBase + firstTap).coerceAtLeast(bufferStart)
        val drop = (keepFrom - bufferStart).toInt().coerceAtMost(bufferSize)
        if (drop > 0 && drop >= bufferSize / 2) {
            buffer.copyInto(buffer, 0, drop, bufferSize)
            bufferSize -= drop
            bufferStart += drop
        }
    }

    private fun toShort(value: Float): Short = value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    companion object {
        const val OUTPUT_RATE = 16_000
        const val CUTOFF_HZ = 7_600.0
        const val ZERO_CROSSINGS = 32
        private const val MIN_INPUT_RATE = 4_000
        private const val MAX_INPUT_RATE = 384_000
        private const val MAX_CHANNELS = 8
        private const val MAX_PHASES = 1_024
        private const val INITIAL_BUFFER = 8_192

        private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

        private fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b
    }
}
