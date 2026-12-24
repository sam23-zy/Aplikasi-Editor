package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.music.synth.Rng
import kotlin.math.max
import kotlin.math.min

/**
 * Chooses where in a video each of its runs plays (design §6.3 step 5). The windows are taken in
 * time order: each starts at least 0.5 s after the one before and leaves room for those after it.
 * Candidate starts step by 0.25 s from the earliest, in whole milliseconds. Without [rng] (seed 0)
 * the best window wins, the earliest of equals; with it, the window is drawn among those within
 * 0.05 of the best.
 */
internal object FootageChooser {
    private const val STEP_US = 250_000L
    private const val NEAR_BEST = 0.05
    private const val MS = 1_000L

    /** The source start of each window in [windowsUs], in order. */
    fun choose(footage: Footage, windowsUs: List<Long>, rng: Rng?): List<Long> {
        val starts = ArrayList<Long>(windowsUs.size)
        var earliestUs = 0L
        windowsUs.forEachIndexed { i, windowUs ->
            var roomAfterUs = 0L
            for (j in i + 1 until windowsUs.size) roomAfterUs += GAP_US + windowsUs[j]
            val latestUs = min(footage.durationUs - windowUs - roomAfterUs, footage.durationUs - windowUs)
            val start = if (latestUs < earliestUs) {
                // The layout keeps room for every window, so only rounding can get here: fit it in.
                max(0L, min(earliestUs, footage.durationUs - windowUs))
            } else {
                pick(footage, candidates(earliestUs, latestUs), windowUs, rng)
            }
            starts += start
            earliestUs = start + windowUs + GAP_US
        }
        return starts
    }

    private fun candidates(earliestUs: Long, latestUs: Long): List<Long> {
        val first = (earliestUs + MS - 1) / MS * MS
        if (first > latestUs) return listOf(latestUs)
        return generateSequence(first) { it + STEP_US }.takeWhile { it <= latestUs }.toList()
    }

    private fun pick(footage: Footage, candidates: List<Long>, windowUs: Long, rng: Rng?): Long {
        val scores = DoubleArray(candidates.size) { footage.windowScore(candidates[it], windowUs) }
        val best = scores.max()
        if (rng == null) return candidates[scores.indexOfFirst { it >= best - 1e-9 }]
        val near = candidates.indices.filter { scores[it] >= best - NEAR_BEST }
        return candidates[near[rng.nextInt(near.size)]]
    }
}
