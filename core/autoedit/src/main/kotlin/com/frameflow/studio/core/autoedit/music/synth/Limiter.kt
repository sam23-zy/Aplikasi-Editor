package com.frameflow.studio.core.autoedit.music.synth

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A look-ahead peak limiter for a stereo pair, both sides at one gain. For each sample it holds
 * the lowest gain the next [lookAheadS] needs, lets it recover over [releaseS], and smooths it
 * with a moving average as long as the look-ahead; delaying the sound by one sample less than
 * that window means every sample meets a gain that already fits it. The output is [latency]
 * frames late, and never above [ceiling].
 */
internal class Limiter(
    private val ceiling: Float,
    sampleRate: Int,
    lookAheadS: Double = 0.005,
    releaseS: Double = 0.15,
) {
    private val window = (lookAheadS * sampleRate).roundToInt().coerceAtLeast(1)
    val latency: Int = window - 1
    private val release = exp(-1.0 / (releaseS * sampleRate))
    private val delayedLeft = FloatArray(window)
    private val delayedRight = FloatArray(window)
    private var delayIndex = 0
    private val minIndex = LongArray(window + 1)
    private val minValue = DoubleArray(window + 1)
    private var minHead = 0
    private var minSize = 0
    private val averaged = DoubleArray(window)
    private var averageIndex = 0
    private var averageSum = window.toDouble()
    private var released = 1.0
    private var count = 0L
    var outLeft = 0f
        private set
    var outRight = 0f
        private set

    init {
        averaged.fill(1.0)
    }

    fun process(left: Float, right: Float) {
        val peak = max(abs(left), abs(right))
        val needed = if (peak > ceiling) (ceiling / peak).toDouble() else 1.0
        val held = slidingMin(needed)
        released = if (held < released) held else held + (released - held) * release
        averageSum += released - averaged[averageIndex]
        averaged[averageIndex] = released
        averageIndex = if (averageIndex + 1 == window) 0 else averageIndex + 1
        val gain = (averageSum / window).coerceAtMost(1.0).toFloat()
        val readIndex = if (delayIndex + 1 == window) 0 else delayIndex + 1
        delayedLeft[delayIndex] = left
        delayedRight[delayIndex] = right
        outLeft = (delayedLeft[readIndex] * gain).coerceIn(-ceiling, ceiling)
        outRight = (delayedRight[readIndex] * gain).coerceIn(-ceiling, ceiling)
        delayIndex = readIndex
        count++
    }

    /** The lowest of the last [window] needed gains, kept in a deque whose values rise from front to back. */
    private fun slidingMin(value: Double): Double {
        val capacity = minIndex.size
        while (minSize > 0 && minValue[(minHead + minSize - 1) % capacity] >= value) minSize--
        val tail = (minHead + minSize) % capacity
        minIndex[tail] = count
        minValue[tail] = value
        minSize++
        while (minIndex[minHead] <= count - window) {
            minHead = (minHead + 1) % capacity
            minSize--
        }
        return minValue[minHead]
    }
}
