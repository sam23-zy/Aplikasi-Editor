package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scores the request's footage (design §6.3 step 5). Every frame measure is normalised min–max
 * across all samples of the request, a measure that is the same everywhere counting as 0.5:
 * - quality = 0.35·sharpness + 0.25·exposure + 0.2·colourfulness + 0.2·(1 − clipping), where
 *   exposure = 1 − 2·|luma − 0.5| before it is normalised;
 * - a sample's score = 0.6·quality + 0.3·(1 − |motion − the motion target|) + the sound weight ×
 *   loudness, loudness mapping −50..0 dBFS to 0..1 (0 without sound). Auto Edit takes both from
 *   its style; a template uses a neutral target of 0.5 and no sound weight.
 * A sample with normalised motion over 0.7 and sharpness under 0.3 is shaky.
 */
internal class Scoring(items: List<PlanItem>, private val motionTarget: Float, private val soundWeight: Float) {
    /** Scores for an Auto Edit in [style]: its motion target and the weight of the clips' sound. */
    constructor(items: List<PlanItem>, style: AutoEditStyle) : this(items, style.motionTarget, style.soundWeight)

    private val all = items.flatMap { it.analysis?.samples.orEmpty() }
    private val sharpness = Span.over(all) { it.metrics.sharpness }
    private val exposure = Span.over(all) { exposureOf(it) }
    private val colour = Span.over(all) { it.metrics.colourfulness }
    private val clipping = Span.over(all) { it.metrics.clipped }
    private val motion = Span.over(all) { it.motion }

    /** The scored footage of [item], which lasts [durationUs] (a photo's run for a photo). */
    fun footage(item: PlanItem, durationUs: Long): Footage {
        val analysis = requireNotNull(item.analysis)
        val samples = analysis.samples.sortedBy { it.atUs }
        val scores = DoubleArray(samples.size)
        val shaky = BooleanArray(samples.size)
        samples.forEachIndexed { i, sample ->
            val sharp = sharpness.of(sample.metrics.sharpness)
            val quality = 0.35 * sharp + 0.25 * exposure.of(exposureOf(sample)) +
                0.2 * colour.of(sample.metrics.colourfulness) + 0.2 * (1 - clipping.of(sample.metrics.clipped))
            val moving = motion.of(sample.motion)
            val loudness = analysis.loudnessAt(sample.atUs)?.let { ((it + 50f) / 50f).coerceIn(0f, 1f) } ?: 0f
            scores[i] = 0.6 * quality + 0.3 * (1 - abs(moving - motionTarget)) + soundWeight * loudness
            shaky[i] = moving > SHAKY_MOTION && sharp < SHAKY_SHARPNESS
        }
        return Footage(
            durationUs = durationUs,
            times = LongArray(samples.size) { samples[it].atUs },
            scores = scores,
            shaky = shaky,
            boundariesUs = analysis.boundariesUs.sorted().toLongArray(),
        )
    }

    private fun exposureOf(sample: AnalysisSample): Float = 1f - 2f * abs(sample.metrics.meanLuma - 0.5f)

    /** A measure's range across the request. */
    private class Span(private val min: Float, private val max: Float) {
        fun of(value: Float): Double = if (max - min < FLAT) 0.5 else ((value - min) / (max - min)).toDouble().coerceIn(0.0, 1.0)

        companion object {
            private const val FLAT = 1e-6f

            fun over(samples: List<AnalysisSample>, measure: (AnalysisSample) -> Float): Span {
                if (samples.isEmpty()) return Span(0f, 0f)
                var min = Float.POSITIVE_INFINITY
                var max = Float.NEGATIVE_INFINITY
                for (sample in samples) {
                    val value = measure(sample)
                    if (value < min) min = value
                    if (value > max) max = value
                }
                return Span(min, max)
            }
        }
    }

    private companion object {
        const val SHAKY_MOTION = 0.7
        const val SHAKY_SHARPNESS = 0.3
    }
}

/**
 * One item's scored samples. Each sample stands for the footage from its time to the next
 * sample's (the first also from 0, the last to the end), so a window's score is the time-weighted
 * mean of the footage it covers: a window starting a quarter second before the first good sample
 * is worse than one starting on it.
 */
internal class Footage(
    val durationUs: Long,
    private val times: LongArray,
    private val scores: DoubleArray,
    shaky: BooleanArray,
    private val boundariesUs: LongArray,
) {
    /** The mean of the samples' scores; how good the item is when it competes for a place. */
    val meanScore: Double = if (scores.isEmpty()) 0.0 else scores.average()

    private val byScore = scores.sortedArrayDescending()

    // The score's integral from 0 to each sample's time.
    private val integral = DoubleArray(times.size).also { area ->
        for (i in times.indices) {
            area[i] = if (i == 0) scores[0] * times[0] else area[i - 1] + scores[i - 1] * (times[i] - times[i - 1])
        }
    }

    // How many shaky samples come before each index.
    private val shakyBefore = IntArray(times.size + 1).also { count ->
        for (i in times.indices) count[i + 1] = count[i] + if (shaky[i]) 1 else 0
    }

    /** The score of the footage from [startUs] for [lengthUs], with the design's penalties. */
    fun windowScore(startUs: Long, lengthUs: Long): Double {
        val endUs = startUs + lengthUs
        var score = if (times.isEmpty() || lengthUs <= 0) 0.0 else (integralTo(endUs) - integralTo(startUs)) / lengthUs
        if (crossesBoundary(startUs, endUs)) score -= CROSSING_PENALTY
        if (startUs < EDGE_US || endUs > durationUs - EDGE_US) score -= EDGE_PENALTY
        if (hasShake(startUs, endUs)) score -= SHAKE_PENALTY
        return score
    }

    /**
     * The mean score of the footage left when [usedFraction] of it is used, assuming the used part
     * was the best (the chooser prefers it); 0 when nothing is left.
     */
    fun unusedMean(usedFraction: Double): Double {
        if (byScore.isEmpty()) return 0.0
        val used = (byScore.size * usedFraction).roundToInt().coerceIn(0, byScore.size)
        if (used == byScore.size) return 0.0
        var sum = 0.0
        for (i in used until byScore.size) sum += byScore[i]
        return sum / (byScore.size - used)
    }

    private fun integralTo(atUs: Long): Double {
        val i = lastAtOrBefore(atUs)
        return if (i < 0) scores[0] * atUs else integral[i] + scores[i] * (atUs - times[i])
    }

    private fun crossesBoundary(startUs: Long, endUs: Long): Boolean {
        var low = 0
        var high = boundariesUs.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (boundariesUs[mid] <= startUs) low = mid + 1 else high = mid
        }
        return low < boundariesUs.size && boundariesUs[low] < endUs
    }

    private fun hasShake(startUs: Long, endUs: Long): Boolean {
        if (times.isEmpty()) return false
        val first = lastAtOrBefore(startUs).coerceAtLeast(0)
        val last = lastAtOrBefore(endUs - 1).coerceAtLeast(0)
        return shakyBefore[last + 1] - shakyBefore[first] > 0
    }

    /** The index of the last sample at or before [atUs], or −1. */
    private fun lastAtOrBefore(atUs: Long): Int {
        var low = 0
        var high = times.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (times[mid] <= atUs) low = mid + 1 else high = mid
        }
        return low - 1
    }

    private companion object {
        const val CROSSING_PENALTY = 0.3
        const val EDGE_PENALTY = 0.1
        const val SHAKE_PENALTY = 0.2
        const val EDGE_US = 300_000L
    }
}
