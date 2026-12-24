package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.model.Transition
import kotlin.math.abs
import kotlin.math.min

/**
 * Which runs start at an accent: a cut on a downbeat (a whole tempo bar from the start on a weak
 * grid), or every 4th cut without music. Transitions in Music Sync and accent-only effects use it.
 */
internal fun accentsOf(runs: List<Run>, music: PlanMusic?): BooleanArray {
    val grid = music?.grid ?: return BooleanArray(runs.size) { it % ACCENT_EVERY == 0 }
    if (grid.isWeak || grid.downbeatsUs.isEmpty()) {
        val barUs = BEATS_PER_BAR * MICROS_PER_MINUTE / grid.bpm
        return BooleanArray(runs.size) { i ->
            val bars = runs[i].startUs / barUs
            abs(bars - Math.round(bars)) * barUs <= ON_BEAT_US
        }
    }
    val downbeats = grid.downbeatsUs.map { it - music.startUs }.toLongArray()
    return BooleanArray(runs.size) { i ->
        val cut = runs[i].startUs
        val at = downbeats.binarySearch(cut).let { if (it >= 0) it else -it - 1 }
        listOfNotNull(downbeats.getOrNull(at - 1), downbeats.getOrNull(at)).any { abs(it - cut) <= ON_BEAT_US }
    }
}

/**
 * The transitions into each run (design §6.3 step 6), decided after the layout and before the
 * footage, since a clip's footage includes the halves of its transitions. A cut becomes a
 * transition with the style's chance at this intensity, drawn from [rng]; Music Sync's fall on
 * accents only. The kind is drawn from the chosen set, and the length is the style's, at most
 * 0.45 of the shorter run beside it, in whole milliseconds; one under 100 ms is dropped. A video
 * without footage for the halves loses its longest transition until its windows fit.
 */
internal object PlanTransitions {
    private const val SHARE_OF_RUN = 0.45
    private const val MS = 1_000L

    fun decide(
        runs: List<Run>,
        entries: List<Entry>,
        options: AutoEditOptions,
        accents: BooleanArray,
        rng: Rng,
    ): Array<Transition?> {
        val style = options.style
        val kinds = options.transitions.kinds(style)
        val transitions = arrayOfNulls<Transition>(runs.size)
        if (kinds.isEmpty()) return transitions
        val chance = options.intensity.chance(style)
        for (k in 1 until runs.size) {
            if (style.downbeatsOnly && !accents[k]) continue
            if (rng.nextFloat() >= chance) continue
            val kind = kinds[rng.nextInt(kinds.size)]
            val shorterUs = min(runs[k - 1].lengthUs, runs[k].lengthUs)
            val lengthUs = min(style.transitionUs, (SHARE_OF_RUN * shorterUs).toLong()) / MS * MS
            if (lengthUs >= Transition.MIN_US) transitions[k] = Transition(kind, lengthUs)
        }
        fitFootage(runs, entries, transitions)
        return transitions
    }

    /** The timeline a run's clip covers: the run, plus half of each transition beside it. */
    fun clipUs(runs: List<Run>, transitions: Array<Transition?>, k: Int): Long =
        runs[k].lengthUs + halfUs(transitions, k) + halfUs(transitions, k + 1)

    private fun halfUs(transitions: Array<Transition?>, k: Int): Long = (transitions.getOrNull(k)?.durationUs ?: 0L) / 2

    private fun fitFootage(runs: List<Run>, entries: List<Entry>, transitions: Array<Transition?>) {
        entries.forEachIndexed { index, entry ->
            if (entry.isPhoto) return@forEachIndexed
            val own = runs.indices.filter { runs[it].entry == index }
            while (true) {
                val neededUs = own.sumOf { sourceUs(clipUs(runs, transitions, it), entry.speed) } + GAP_US * (own.size - 1)
                if (neededUs <= entry.durationUs) break
                val longest = own.flatMap { listOf(it, it + 1) }
                    .filter { it in 1 until runs.size && transitions[it] != null }
                    .maxByOrNull { transitions[it]!!.durationUs } ?: break
                transitions[longest] = null
            }
        }
    }
}

private const val ACCENT_EVERY = 4
private const val BEATS_PER_BAR = 4
private const val MICROS_PER_MINUTE = 60_000_000.0
private const val ON_BEAT_US = 1_000L
