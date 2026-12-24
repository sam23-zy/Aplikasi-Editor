package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.model.MediaKind
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** A usable item as the layout sees it: how much footage it has, at what speed, and how good it is. */
internal class Entry(
    val item: PlanItem,
    val footage: Footage,
    /** The source footage a video has; 0 for a photo. */
    val durationUs: Long,
    val speed: Float,
) {
    val isPhoto: Boolean get() = item.asset.kind == MediaKind.IMAGE
    val score: Double get() = footage.meanScore
    val minRunUs: Long get() = if (isPhoto) PHOTO_MIN_US else MIN_RUN_US
}

/** One run: [entry] (an index into the laid entries) plays from [startUs] to [endUs] on the timeline. */
internal data class Run(val entry: Int, val startUs: Long, val endUs: Long) {
    val lengthUs: Long get() = endUs - startUs
}

/** A layout: the runs in timeline order, where they end, and the entries that got no run at all. */
internal class Laid(val runs: List<Run>, val endUs: Long, val missing: List<Int>, val placed: IntArray)

/**
 * Lays runs on a cut grid (design §6.3 step 4): items in order, one item's runs together, each run
 * reaching the grid's cut [steps] points on. A run is never under 0.4 s (at a fast tempo it takes
 * the next point), a remainder too short for another run joins the run before it, a video's run
 * is shortened to the footage it has left — onto a grid point when one fits, else to the
 * footage's end — and a photo's run is held to 1–5 s.
 */
internal class RunLayout(private val grid: CutGrid, private val steps: Int, val lengthUs: Long) {

    fun lay(entries: List<Entry>, counts: IntArray): Laid {
        val runs = ArrayList<Run>()
        val missing = ArrayList<Int>()
        val placed = IntArray(entries.size)
        var cursor = 0L
        entries.forEachIndexed { index, entry ->
            var usedSourceUs = 0L
            for (r in 0 until counts[index]) {
                val endUs = runEnd(entry, cursor, laterRuns = counts[index] - r - 1, usedSourceUs, placed[index]) ?: break
                runs += Run(index, cursor, endUs)
                usedSourceUs += sourceUs(endUs - cursor, entry.speed)
                placed[index]++
                cursor = endUs
            }
            if (placed[index] == 0) missing += index
        }
        return Laid(runs, cursor, missing, placed)
    }

    private fun runEnd(entry: Entry, cursor: Long, laterRuns: Int, usedSourceUs: Long, placedBefore: Int): Long? {
        if (lengthUs - cursor < entry.minRunUs) return null
        var end = nominalEnd(cursor)
        if (entry.isPhoto) {
            if (end - cursor > PHOTO_MAX_US) end = grid.floor(cursor + PHOTO_MAX_US, cursor + PHOTO_MIN_US - 1) ?: (cursor + PHOTO_MAX_US)
            if (end - cursor < PHOTO_MIN_US) {
                end = grid.ceil(cursor + PHOTO_MIN_US)?.takeIf { it - cursor <= PHOTO_MAX_US } ?: (cursor + PHOTO_MIN_US)
            }
            end = min(end, lengthUs)
            return end.takeIf { it - cursor >= PHOTO_MIN_US }
        }
        val reservedUs = laterRuns * (GAP_US + sourceUs(MIN_RUN_US, entry.speed))
        val availableUs = entry.durationUs - usedSourceUs - GAP_US * placedBefore - reservedUs
        val limitUs = floor(availableUs / entry.speed.toDouble()).toLong()
        if (end - cursor > limitUs) end = grid.floor(cursor + limitUs, cursor + MIN_RUN_US - 1) ?: (cursor + limitUs)
        return end.takeIf { it - cursor >= MIN_RUN_US }
    }

    /** The grid's cut [steps] points on, at least 0.4 s away, taking a remainder under 0.4 s along. */
    private fun nominalEnd(cursor: Long): Long {
        var end = grid.next(cursor, steps) ?: lengthUs
        while (end - cursor < MIN_RUN_US && end < lengthUs) end = grid.next(end, 1) ?: lengthUs
        if (lengthUs - end in 1 until MIN_RUN_US) end = lengthUs
        return end
    }
}

/**
 * Decides which items play and how many runs each gets (design §6.3 step 4): every item first gets
 * one run; while some do not fit, the lowest-scoring item is left out (the latest of equals), the
 * rest keeping their places; then leftover time goes one run at a time to the video with the most
 * good unused footage per run it already has, as long as every run still fits and the edit grows.
 * Dividing by the runs spreads the leftover over the videos in proportion to their good footage,
 * where the footage alone would hand every run to the longest video first.
 */
internal class RunAllocator(private val layout: RunLayout, private val nominalRunUs: Long) {

    class Allocation(val entries: List<Entry>, val laid: Laid, val noRoom: List<Entry>)

    fun allocate(all: List<Entry>): Allocation {
        val kept = all.toMutableList()
        val noRoom = ArrayList<Entry>()
        var counts = IntArray(kept.size) { 1 }
        var laid = layout.lay(kept, counts)
        while (laid.missing.isNotEmpty()) {
            val worst = kept.indices.minWith(compareBy<Int> { kept[it].score }.thenByDescending { it })
            noRoom += kept.removeAt(worst)
            counts = IntArray(kept.size) { 1 }
            laid = layout.lay(kept, counts)
        }
        while (laid.endUs < layout.lengthUs) {
            val grown = candidates(kept, laid).firstNotNullOfOrNull { index ->
                counts[index]++
                val trial = layout.lay(kept, counts)
                val fits = trial.missing.isEmpty() && trial.endUs > laid.endUs && kept.indices.all { trial.placed[it] == counts[it] }
                if (fits) trial else null.also { counts[index]-- }
            } ?: break
            laid = grown
        }
        return Allocation(kept, laid, noRoom)
    }

    /** Videos that have room for one more full run, the most good unused footage per run first. */
    private fun candidates(kept: List<Entry>, laid: Laid): List<Int> {
        val usedUs = LongArray(kept.size)
        for (run in laid.runs) usedUs[run.entry] += sourceUs(run.lengthUs, kept[run.entry].speed)
        return kept.indices
            .filter { !kept[it].isPhoto }
            .mapNotNull { index ->
                val entry = kept[index]
                val unusedUs = entry.durationUs - usedUs[index] - GAP_US * max(0, laid.placed[index] - 1)
                if (unusedUs < GAP_US + sourceUs(nominalRunUs, entry.speed)) return@mapNotNull null
                val goodness = (unusedUs - GAP_US) * entry.footage.unusedMean(usedUs[index].toDouble() / entry.durationUs)
                index to goodness / (laid.placed[index] + 1)
            }
            .sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })
            .map { it.first }
    }
}

/** The source footage a run of [runUs] on the timeline plays at [speed]. */
internal fun sourceUs(runUs: Long, speed: Float): Long = (runUs * speed.toDouble()).roundToLong()

internal const val MIN_RUN_US = 400_000L
internal const val GAP_US = 500_000L
internal const val PHOTO_MIN_US = 1_000_000L
internal const val PHOTO_MAX_US = 5_000_000L
