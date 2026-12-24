package com.frameflow.studio.core.autoedit.beat

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Finds the beat of music: its tempo from the autocorrelation of the onset envelope, weighted
 * towards 120 BPM; its beats by Ellis's dynamic programme; its downbeats as the phase of every
 * fourth beat with the most low-band onsets; and how sure it is.
 */
object BeatTracker {
    const val SAMPLE_RATE = 22_050

    private const val MIN_BPM = 40.0
    private const val MAX_BPM = 200.0
    private const val PRIOR_BPM = 120.0
    private const val TIGHTNESS = 100.0
    private const val BEATS_PER_BAR = 4
    private const val ACTIVE_SHARE = 0.05f
    private const val DOWNBEAT_REACH = 2

    fun analyze(mono: FloatArray, sampleRate: Int): BeatGrid =
        track(OnsetEnvelopeBuilder(sampleRate).apply { accept(mono) }.finish())

    fun track(envelope: OnsetEnvelope): BeatGrid {
        val onsets = envelope.strength
        val fps = envelope.framesPerSecond
        if (onsets.size < 2 || onsets.none { it > 0f }) return silent()
        val period = tempoPeriod(onsets, fps) ?: return silent()
        val tracked = trimmed(dynamicBeats(onsets, period), onsets, period)
        if (tracked.size < 2) return BeatGrid(60 * fps / period, tracked.map(envelope::timeUs), emptyList(), 0f)
        val fit = fit(tracked, period)
        val downbeats = downbeats(tracked, fit.indices, envelope.lowBand)
        return BeatGrid(
            bpm = 60 * fps / fit.period,
            beatsUs = tracked.map(envelope::timeUs),
            downbeatsUs = downbeats.map(envelope::timeUs),
            confidence = confidence(onsets, fit, tracked.first(), tracked.last()),
        )
    }

    private fun silent() = BeatGrid(PRIOR_BPM, emptyList(), emptyList(), 0f)

    /**
     * Frames per beat: the peak over 40–200 BPM of Ellis's TPS2, the autocorrelation weighted by a
     * log-normal prior at 120 BPM plus half its value at twice the lag, refined by a parabola. The
     * doubled lag keeps a strong backbeat on 2 and 4 from halving the tempo.
     */
    private fun tempoPeriod(onsets: FloatArray, fps: Double): Double? {
        val minLag = floor(fps * 60 / MAX_BPM).toInt().coerceAtLeast(2)
        val maxLag = min(ceil(fps * 60 / MIN_BPM).toInt(), onsets.size - 2)
        if (maxLag <= minLag) return null
        val mean = onsets.average()
        val centred = DoubleArray(onsets.size) { onsets[it] - mean }
        val priorLag = fps * 60 / PRIOR_BPM
        val longest = min(2 * maxLag + 3, centred.size - 1)
        val weighted = DoubleArray(longest + 1)
        for (lag in minLag - 1..longest) {
            var sum = 0.0
            for (t in 0 until centred.size - lag) sum += centred[t] * centred[t + lag]
            val octaves = ln(lag / priorLag) / ln(2.0)
            weighted[lag] = sum * exp(-0.5 * octaves * octaves)
        }
        fun at(lag: Int) = if (lag <= longest) weighted[lag] else 0.0
        fun tps2(lag: Int) = at(lag) + 0.5 * at(2 * lag) + 0.25 * at(2 * lag - 1) + 0.25 * at(2 * lag + 1)
        var best = minLag
        for (lag in minLag..maxLag) if (tps2(lag) > tps2(best)) best = lag
        val before = tps2(best - 1)
        val peak = tps2(best)
        val after = tps2(best + 1)
        val curve = before - 2 * peak + after
        val shift = if (curve < 0) (0.5 * (before - after) / curve).coerceIn(-0.5, 0.5) else 0.0
        return best + shift
    }

    /** Ellis's dynamic programme: each beat's score is its onset plus the best earlier beat's, less a cost for straying from [period]. */
    private fun dynamicBeats(onsets: FloatArray, period: Double): List<Int> {
        val spread = sqrt(onsets.map { it.toDouble() * it }.average() - onsets.average().let { it * it })
        if (spread <= 0.0) return emptyList()
        val local = DoubleArray(onsets.size) { onsets[it] / spread }
        val size = local.size
        val score = DoubleArray(size)
        val back = IntArray(size) { -1 }
        val shortest = (period / 2).roundToInt().coerceAtLeast(1)
        val longest = (period * 2).roundToInt()
        for (t in 0 until size) {
            val last = t - shortest
            if (last < 0) {
                score[t] = local[t]
                continue
            }
            var bestScore = Double.NEGATIVE_INFINITY
            var bestFrom = -1
            for (from in max(0, t - longest)..last) {
                val stray = ln((t - from) / period)
                val candidate = score[from] - TIGHTNESS * stray * stray
                if (candidate > bestScore) {
                    bestScore = candidate
                    bestFrom = from
                }
            }
            score[t] = local[t] + bestScore
            back[t] = bestFrom
        }
        var end = size - 1
        for (t in max(0, size - period.roundToInt())..size - 1) if (score[t] > score[end]) end = t
        val beats = ArrayList<Int>()
        var t = end
        while (t >= 0) {
            beats += t
            t = back[t]
        }
        beats.reverse()
        return beats
    }

    /** Leaves out beats the programme laid over silence before the music starts or after it ends. */
    private fun trimmed(beats: List<Int>, onsets: FloatArray, period: Double): List<Int> {
        val loudest = onsets.max()
        val first = onsets.indexOfFirst { it > loudest * ACTIVE_SHARE }
        val last = onsets.indexOfLast { it > loudest * ACTIVE_SHARE }
        val margin = period / 2
        return beats.filter { it >= first - margin && it <= last + margin }
    }

    private class Fit(val period: Double, val phase: Double, val indices: IntArray)

    /** The steady grid nearest the beats: each beat's number counts the periods since the first, and a least-squares line gives the period. */
    private fun fit(beats: List<Int>, period: Double): Fit {
        val indices = IntArray(beats.size)
        for (j in 1 until beats.size) indices[j] = indices[j - 1] + max(1, ((beats[j] - beats[j - 1]) / period).roundToInt())
        val meanN = indices.average()
        val meanT = beats.average()
        var covariance = 0.0
        var variance = 0.0
        for (j in beats.indices) {
            covariance += (indices[j] - meanN) * (beats[j] - meanT)
            variance += (indices[j] - meanN) * (indices[j] - meanN)
        }
        val fitted = if (variance > 0) covariance / variance else period
        return Fit(fitted, meanT - fitted * meanN, indices)
    }

    /** The beats of the phase (of four) whose beats carry the most low-band onsets. */
    private fun downbeats(beats: List<Int>, indices: IntArray, lowBand: FloatArray): List<Int> {
        val energy = DoubleArray(BEATS_PER_BAR)
        beats.forEachIndexed { j, frame ->
            var peak = 0f
            for (f in max(0, frame - DOWNBEAT_REACH)..min(lowBand.size - 1, frame + DOWNBEAT_REACH)) peak = max(peak, lowBand[f])
            energy[indices[j] % BEATS_PER_BAR] += peak.toDouble()
        }
        var phase = 0
        for (p in 1 until BEATS_PER_BAR) if (energy[p] > energy[phase]) phase = p
        return beats.filterIndexed { j, _ -> indices[j] % BEATS_PER_BAR == phase }
    }

    /**
     * The mean onset strength on the fitted steady grid against its mean overall, between the
     * first and last beat, mapped from 1..3 to 0..1. The grid, not the tracked beats, is used:
     * the programme picks local peaks, which stand out even in noise.
     */
    private fun confidence(onsets: FloatArray, fit: Fit, first: Int, last: Int): Float {
        val smooth = FloatArray(onsets.size) { i ->
            val before = onsets[max(0, i - 1)]
            val after = onsets[min(onsets.size - 1, i + 1)]
            0.25f * before + 0.5f * onsets[i] + 0.25f * after
        }
        var overall = 0.0
        for (i in first..last) overall += smooth[i]
        overall /= (last - first + 1)
        if (overall <= 0.0) return 0f
        var sum = 0.0
        var count = 0
        var n = ceil((first - fit.phase) / fit.period).toInt()
        while (true) {
            val frame = (fit.phase + n * fit.period).roundToInt()
            if (frame > last) break
            if (frame >= first) {
                sum += smooth[frame]
                count++
            }
            n++
        }
        if (count == 0) return 0f
        val ratio = sum / count / overall
        return ((ratio - 1) / 2).coerceIn(0.0, 1.0).toFloat()
    }
}
