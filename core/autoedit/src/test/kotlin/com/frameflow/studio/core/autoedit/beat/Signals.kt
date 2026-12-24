package com.frameflow.studio.core.autoedit.beat

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.random.Random

/** Test sounds at [RATE]: click trains, a drum pattern, accented beats and noise. */
internal object Signals {
    const val RATE = BeatTracker.SAMPLE_RATE
    const val OFFSET_S = 0.25

    /** The times of beats at [bpm] from [OFFSET_S], in microseconds, for [seconds]. */
    fun beatTimesUs(bpm: Double, seconds: Double): List<Long> {
        val beat = 60.0 / bpm
        return generateSequence(OFFSET_S) { it + beat }.takeWhile { it < seconds - 0.05 }.map { (it * 1e6).roundToLong() }.toList()
    }

    /** 2 ms bursts of a [hz] sine on every beat. */
    fun clicks(bpm: Double, seconds: Double, hz: Double = 1_000.0): FloatArray {
        val out = FloatArray((seconds * RATE).toInt())
        for (atUs in beatTimesUs(bpm, seconds)) burst(out, atUs, hz, lengthS = 0.002, amplitude = 0.8, decayS = 1.0)
        return out
    }

    /** A kick on beats 1 and 3, a snare on 2 and 4, and eighth-note hats 12 dB under the snare. */
    fun drums(bpm: Double, seconds: Double): FloatArray {
        val out = FloatArray((seconds * RATE).toInt())
        val random = Random(11)
        val beats = beatTimesUs(bpm, seconds)
        val halfUs = (30e6 / bpm).roundToLong()
        beats.forEachIndexed { index, atUs ->
            if (index % 2 == 0) kick(out, atUs) else noise(out, atUs, random, amplitude = 0.6, decayS = 0.06)
            noise(out, atUs, random, amplitude = 0.15, decayS = 0.02, highPass = true)
            noise(out, atUs + halfUs, random, amplitude = 0.15, decayS = 0.02, highPass = true)
        }
        return out
    }

    /** A 60 Hz kick on every fourth beat (from the first) and 3 kHz clicks on the others. */
    fun accented(bpm: Double, seconds: Double): FloatArray {
        val out = FloatArray((seconds * RATE).toInt())
        beatTimesUs(bpm, seconds).forEachIndexed { index, atUs ->
            if (index % 4 == 0) kick(out, atUs) else burst(out, atUs, 3_000.0, lengthS = 0.002, amplitude = 0.8, decayS = 1.0)
        }
        return out
    }

    fun whiteNoise(seconds: Double, seed: Int): FloatArray {
        val random = Random(seed)
        return FloatArray((seconds * RATE).toInt()) { (random.nextFloat() * 2f - 1f) * 0.5f }
    }

    private fun kick(out: FloatArray, atUs: Long) = burst(out, atUs, 60.0, lengthS = 0.12, amplitude = 0.9, decayS = 0.05)

    private fun burst(out: FloatArray, atUs: Long, hz: Double, lengthS: Double, amplitude: Double, decayS: Double) {
        val start = (atUs * RATE / 1_000_000).toInt()
        val length = (lengthS * RATE).toInt()
        for (i in 0 until length) {
            val index = start + i
            if (index !in out.indices) return
            val t = i.toDouble() / RATE
            out[index] += (amplitude * exp(-t / decayS) * sin(2 * PI * hz * t)).toFloat()
        }
    }

    private fun noise(out: FloatArray, atUs: Long, random: Random, amplitude: Double, decayS: Double, highPass: Boolean = false) {
        val start = (atUs * RATE / 1_000_000).toInt()
        val length = (decayS * 5 * RATE).toInt()
        var previous = 0f
        for (i in 0 until length) {
            val index = start + i
            if (index !in out.indices) return
            val white = random.nextFloat() * 2f - 1f
            val sample = if (highPass) (white - previous) / 2f else white
            previous = white
            out[index] += (amplitude * exp(-(i.toDouble() / RATE) / decayS) * sample).toFloat()
        }
    }
}
