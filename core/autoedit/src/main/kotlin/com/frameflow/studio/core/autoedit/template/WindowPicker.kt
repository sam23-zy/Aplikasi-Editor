package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.plan.Footage

/**
 * Where each use of a video in a template plays (design §9). A video used again gives its next
 * best window, so a reused video moves on through its footage instead of repeating itself.
 */
internal object WindowPicker {
    private const val STEP_US = 250_000L
    private const val TIE = 1e-9

    /**
     * The start of the best-scoring window of [windowUs] that overlaps none of [taken], or of the
     * best window of all when every one does. Starts step 0.25 s from 0, in whole milliseconds,
     * and the earliest of equals wins. A window as long as the footage, or longer, starts at 0.
     */
    fun next(footage: Footage, windowUs: Long, taken: List<LongRange>): Long {
        val latestUs = footage.durationUs - windowUs
        if (latestUs <= 0) return 0
        val starts = (0L..latestUs step STEP_US).toList()
        val scores = starts.map { footage.windowScore(it, windowUs) }
        val free = starts.indices.filter { i -> taken.none { it.overlaps(starts[i], windowUs) } }
        return starts[best(free.ifEmpty { starts.indices.toList() }, scores)]
    }

    private fun best(candidates: List<Int>, scores: List<Double>): Int {
        var best = candidates.first()
        for (i in candidates) if (scores[i] > scores[best] + TIE) best = i
        return best
    }

    private fun LongRange.overlaps(startUs: Long, lengthUs: Long): Boolean = !isEmpty() && startUs <= last && first < startUs + lengthUs
}
