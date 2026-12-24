package com.frameflow.studio.core.autoedit.analysis

import kotlin.math.roundToInt

/** A moment to sample a video at: one of its key frames (quick to read), or an exact frame between them. */
data class SampleTime(val atUs: Long, val keyFrame: Boolean)

/**
 * When to look at a video (design §4): at most [MAX_KEY_FRAMES] of its key frames, spread evenly,
 * and where they leave more than 4 s unseen, exact frames every 2 s, at most [MAX_EXTRA] of them,
 * spread evenly over the gaps. A video with no key frame known is sampled from its start.
 */
object SampleTimes {
    const val MAX_KEY_FRAMES = 48
    const val MAX_EXTRA = 24

    /** How long after a sample its motion partner is read. */
    const val PARTNER_US = 120_000L

    private const val WIDE_GAP_US = 4_000_000L
    private const val FILL_EVERY_US = 2_000_000L

    /** The samples, in time order, for key frames at [keyFramesUs] in a video lasting [durationUs] (0 when unknown). */
    fun choose(keyFramesUs: List<Long>, durationUs: Long): List<SampleTime> {
        val inside = keyFramesUs.filter { it >= 0 && (durationUs <= 0 || it < durationUs) }.distinct().sorted()
        val kept = evenly(inside, MAX_KEY_FRAMES)
        val wanted = ArrayList<Long>()
        if (kept.isEmpty()) {
            wanted += 0L
            if (durationUs > WIDE_GAP_US) fill(wanted, 0, durationUs)
        } else {
            if (kept.first() > WIDE_GAP_US) {
                wanted += 0L
                fill(wanted, 0, kept.first())
            }
            kept.forEachIndexed { i, at ->
                val next = kept.getOrNull(i + 1) ?: durationUs
                if (next - at > WIDE_GAP_US) fill(wanted, at, next)
            }
        }
        val extras = evenly(wanted, MAX_EXTRA)
        return (kept.map { SampleTime(it, keyFrame = true) } + extras.map { SampleTime(it, keyFrame = false) }).sortedBy { it.atUs }
    }

    /** Every 2 s after [fromUs], before [toUs]. */
    private fun fill(into: MutableList<Long>, fromUs: Long, toUs: Long) {
        var at = fromUs + FILL_EVERY_US
        while (at < toUs) {
            into += at
            at += FILL_EVERY_US
        }
    }

    /** [max] of [times] spread evenly by position, the first and last included; all of them when there are no more. */
    private fun evenly(times: List<Long>, max: Int): List<Long> {
        if (times.size <= max) return times
        val step = (times.size - 1) / (max - 1).toDouble()
        return List(max) { times[(it * step).roundToInt()] }
    }
}
