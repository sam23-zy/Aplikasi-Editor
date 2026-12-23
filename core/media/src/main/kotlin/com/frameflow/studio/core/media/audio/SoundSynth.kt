package com.frameflow.studio.core.media.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh
import kotlin.random.Random

/**
 * The app's own sound effects, made by [SoundSynth]. [id] names one in `ff-sound:` URIs. Each lasts
 * at least the shortest clip, so it can be put on the timeline: Click and Tap end in silence.
 */
enum class Sound(val id: String, val durationUs: Long) {
    WHOOSH("whoosh", 800_000),
    SWISH("swish", 350_000),
    POP("pop", 120_000),
    CLICK("click", 100_000),
    TAP("tap", 100_000),
    DING("ding", 1_200_000),
    CHIME("chime", 1_600_000),
    RISE("rise", 1_500_000),
    DROP("drop", 1_000_000),
    BOOM("boom", 1_400_000),
    SHUTTER("shutter", 250_000),
    SPARKLE("sparkle", 1_200_000),
}

/**
 * Makes the [Sound]s from oscillators, filtered noise and envelopes: originals, free of licences.
 * The same sound always comes out the same (its noise is seeded by the sound). Each is normalized
 * to a peak of −1 dBFS, after a 1 ms fade in and a 5 ms fade out so it never clicks.
 */
object SoundSynth {
    const val SAMPLE_RATE = 48_000
    private val PEAK = 10.0.pow(-1.0 / 20)
    private const val FADE_IN_SAMPLES = SAMPLE_RATE / 1_000
    private const val FADE_OUT_SAMPLES = SAMPLE_RATE / 200

    /** [sound] as 16-bit mono samples at [SAMPLE_RATE]. */
    fun render(sound: Sound): ShortArray {
        val length = (sound.durationUs * SAMPLE_RATE / 1_000_000).toInt()
        val random = Random(sound.ordinal + 1)
        val signal = DoubleArray(length)
        val seconds = length.toDouble() / SAMPLE_RATE
        when (sound) {
            Sound.WHOOSH -> whoosh(signal, random)
            Sound.SWISH -> swish(signal, random, seconds)
            Sound.POP -> pop(signal, seconds)
            Sound.CLICK -> click(signal, random)
            Sound.TAP -> tap(signal, random)
            Sound.DING -> ding(signal)
            Sound.CHIME -> chime(signal)
            Sound.RISE -> rise(signal, random, seconds)
            Sound.DROP -> drop(signal, seconds)
            Sound.BOOM -> boom(signal, random, seconds)
            Sound.SHUTTER -> shutter(signal, random)
            Sound.SPARKLE -> sparkle(signal, random)
        }
        return finished(signal)
    }

    /** White noise through a band-pass sweeping 300 Hz → 3 kHz → 600 Hz; it swells for 0.35 s, then dies away. */
    private fun whoosh(out: DoubleArray, random: Random) {
        val filter = BandPass(q = 1.8)
        val peakAt = 0.35
        val rest = out.size.toDouble() / SAMPLE_RATE - peakAt
        out.fill { t ->
            val centre = if (t < peakAt) sweep(300.0, 3_000.0, t / peakAt) else sweep(3_000.0, 600.0, (t - peakAt) / rest)
            val envelope = if (t < peakAt) sin(PI / 2 * t / peakAt).squared() else cos(PI / 2 * ((t - peakAt) / rest).coerceAtMost(1.0)).squared()
            filter.next(noise(random), centre) * envelope
        }
    }

    /** Noise through a band-pass sweeping 1.5 → 6 kHz; 50 ms to rise, then a quick decay. */
    private fun swish(out: DoubleArray, random: Random, seconds: Double) {
        val filter = BandPass(q = 2.0)
        val attack = 0.05
        out.fill { t ->
            val envelope = if (t < attack) sin(PI / 2 * t / attack).squared() else exp(-(t - attack) / 0.08) * (1 - (t - attack) / (seconds - attack))
            filter.next(noise(random), sweep(1_500.0, 6_000.0, t / seconds)) * envelope
        }
    }

    /** A sine falling 600 → 180 Hz: a 2 ms attack, then a decay of τ 25 ms. */
    private fun pop(out: DoubleArray, seconds: Double) {
        val tone = Oscillator()
        out.fill { t ->
            val envelope = if (t < 0.002) t / 0.002 else exp(-(t - 0.002) / 0.025)
            sin(tone.next(sweep(600.0, 180.0, t / seconds))) * envelope
        }
    }

    /**
     * A 3 ms burst of noise and a 2.5 kHz ping of τ 4 ms. Both swell for about 1.5 ms, so the click
     * is loudest after the fade in rather than inside it.
     */
    private fun click(out: DoubleArray, random: Random) {
        out.fill { t ->
            val burst = when {
                t < 0.0015 -> sin(PI / 2 * t / 0.0015).squared()
                t < 0.003 -> (0.003 - t) / 0.0015
                else -> 0.0
            }
            noise(random) * burst + 0.8 * sin(2 * PI * 2_500 * t) * (1 - exp(-t / 0.0008)) * exp(-t / 0.004)
        }
    }

    /** A 180 Hz sine and low-passed noise, together dying with τ 12 ms. */
    private fun tap(out: DoubleArray, random: Random) {
        val filter = LowPass(1_500.0)
        out.fill { t -> (sin(2 * PI * 180 * t) + 0.6 * filter.next(noise(random))) * exp(-t / 0.012) }
    }

    /** 1318.5 Hz with a partial at 2.76 times it, at 0.3; τ 0.35 s. */
    private fun ding(out: DoubleArray) {
        val hz = 1_318.5
        out.fill { t -> (sin(2 * PI * hz * t) + 0.3 * sin(2 * PI * hz * 2.76 * t)) * exp(-t / 0.35) }
    }

    /** 1046.5, 1318.5 and 1568 Hz struck at 0, 0.12 and 0.24 s, each with partials at 2× (0.4) and 3× (0.2); τ 0.5 s. */
    private fun chime(out: DoubleArray) {
        val notes = listOf(1_046.5 to 0.0, 1_318.5 to 0.12, 1_568.0 to 0.24)
        out.fill { t ->
            notes.sumOf { (hz, start) ->
                if (t < start) {
                    0.0
                } else {
                    val u = t - start
                    (sin(2 * PI * hz * u) + 0.4 * sin(2 * PI * 2 * hz * u) + 0.2 * sin(2 * PI * 3 * hz * u)) * exp(-u / 0.5)
                }
            }
        }
    }

    /** A triangle sweeping 200 → 1600 Hz over rising band-passed noise, growing to its end, then a 30 ms release. */
    private fun rise(out: DoubleArray, random: Random, seconds: Double) {
        val tone = Oscillator()
        val filter = BandPass(q = 1.5)
        val release = 0.03
        out.fill { t ->
            val x = t / seconds
            val hz = sweep(200.0, 1_600.0, x)
            val triangle = 2 / PI * asin(sin(tone.next(hz)))
            val hiss = filter.next(noise(random), 2 * hz) * 0.6 * x * x
            val envelope = if (t < seconds - release) t / (seconds - release) else (seconds - t) / release
            (triangle + hiss) * envelope
        }
    }

    /** A sine falling 1200 → 80 Hz, dying away. */
    private fun drop(out: DoubleArray, seconds: Double) {
        val tone = Oscillator()
        out.fill { t -> sin(tone.next(sweep(1_200.0, 80.0, t / seconds))) * exp(-t / 0.35) * (1 - t / seconds) }
    }

    /** A sine falling 90 → 55 Hz and a 0.15 s burst of low noise, τ 0.4 s, saturated. */
    private fun boom(out: DoubleArray, random: Random, seconds: Double) {
        val tone = Oscillator()
        val filter = LowPass(300.0)
        out.fill { t ->
            val noise = filter.next(noise(random))
            val burst = if (t < 0.15) 3 * noise * (1 - t / 0.15) else 0.0
            tanh(2.5 * (sin(tone.next(sweep(90.0, 55.0, t / seconds))) + burst) * exp(-t / 0.4))
        }
    }

    /**
     * Two clicks of noise at 0 and 0.09 s, band-passed to 2–6 kHz, each of τ 15 ms. Each swells for
     * about a millisecond, so neither starts at full strength and the first is loudest after the fade in.
     */
    private fun shutter(out: DoubleArray, random: Random) {
        // A band-pass centred between 2 and 6 kHz, as wide as they are apart.
        val centre = sqrt(2_000.0 * 6_000.0)
        val filter = BandPass(q = centre / 4_000.0)
        fun click(u: Double) = if (u < 0) 0.0 else (1 - exp(-u / 0.0008)) * exp(-u / 0.015)
        out.fill { t -> filter.next(noise(random), centre) * (click(t) + 0.8 * click(t - 0.09)) }
    }

    /** 14 pings at 2–6 kHz, at seeded times, each of τ 60 ms. */
    private fun sparkle(out: DoubleArray, random: Random) {
        val last = out.size.toDouble() / SAMPLE_RATE - 0.2
        val pings = List(14) { Triple(random.nextDouble() * last, 2_000 + random.nextDouble() * 4_000, 0.5 + 0.5 * random.nextDouble()) }
        out.fill { t ->
            pings.sumOf { (start, hz, level) -> if (t < start) 0.0 else level * sin(2 * PI * hz * (t - start)) * exp(-(t - start) / 0.06) }
        }
    }

    /** Fades [signal] in and out, scales its peak to −1 dBFS and rounds it to 16 bits. */
    private fun finished(signal: DoubleArray): ShortArray {
        for (i in 0 until FADE_IN_SAMPLES) signal[i] *= i.toDouble() / FADE_IN_SAMPLES
        for (j in 0 until FADE_OUT_SAMPLES) signal[signal.size - 1 - j] *= j.toDouble() / FADE_OUT_SAMPLES
        val loudest = signal.maxOf { abs(it) }
        val gain = if (loudest == 0.0) 0.0 else PEAK * Short.MAX_VALUE / loudest
        return ShortArray(signal.size) { (signal[it] * gain).roundToInt().coerceIn(-Short.MAX_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort() }
    }

    private inline fun DoubleArray.fill(sample: (seconds: Double) -> Double) {
        for (i in indices) this[i] = sample(i.toDouble() / SAMPLE_RATE)
    }

    private fun noise(random: Random): Double = random.nextDouble() * 2 - 1

    /** From [from] to [to] Hz, [x] (0..1) of the way, evenly in pitch. */
    private fun sweep(from: Double, to: Double, x: Double): Double = from * (to / from).pow(x.coerceIn(0.0, 1.0))

    private fun Double.squared() = this * this

    /** The phase of a tone whose pitch changes as it plays. */
    private class Oscillator {
        private var phase = 0.0

        /** The phase for this sample, then a step at [hz]. */
        fun next(hz: Double): Double = phase.also { phase = (phase + 2 * PI * hz / SAMPLE_RATE) % (2 * PI) }
    }

    /** A state-variable band-pass (topology-preserving, stable at any centre) with unity gain at its centre. */
    private class BandPass(q: Double) {
        private val k = 1 / q
        private var ic1 = 0.0
        private var ic2 = 0.0

        fun next(input: Double, centreHz: Double): Double {
            val g = tan(PI * centreHz.coerceIn(20.0, 0.45 * SAMPLE_RATE) / SAMPLE_RATE)
            val a1 = 1 / (1 + g * (g + k))
            val a2 = g * a1
            val a3 = g * a2
            val v3 = input - ic2
            val v1 = a1 * ic1 + a2 * v3
            val v2 = ic2 + a2 * ic1 + a3 * v3
            ic1 = 2 * v1 - ic1
            ic2 = 2 * v2 - ic2
            return k * v1
        }
    }

    /** A one-pole low-pass at [cutoffHz]. */
    private class LowPass(cutoffHz: Double) {
        private val a = 1 - exp(-2 * PI * cutoffHz / SAMPLE_RATE)
        private var y = 0.0

        fun next(input: Double): Double {
            y += a * (input - y)
            return y
        }
    }
}
