package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.music.synth.Rng
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Where cuts may fall, as times from the start of the edit: sorted, from 0 to the edit's length.
 * Runs between cuts are laid on these points.
 */
class CutGrid(val pointsUs: LongArray) {
    init {
        require(pointsUs.isNotEmpty() && pointsUs.first() == 0L) { "A cut grid starts at 0" }
        require((1 until pointsUs.size).all { pointsUs[it] > pointsUs[it - 1] }) { "A cut grid's points rise" }
    }

    /** The [steps]-th point after [fromUs], or null past the end. */
    fun next(fromUs: Long, steps: Int): Long? {
        require(steps >= 1) { "A run spans at least one step" }
        val index = firstAbove(fromUs) + steps - 1
        return pointsUs.getOrNull(index)
    }

    /** The last point at or before [atUs] that is after [afterUs], or null. */
    fun floor(atUs: Long, afterUs: Long): Long? {
        val index = firstAbove(atUs) - 1
        val point = pointsUs.getOrNull(index) ?: return null
        return point.takeIf { it > afterUs }
    }

    /** The first point at or after [atUs], or null. */
    fun ceil(atUs: Long): Long? = pointsUs.getOrNull(firstAbove(atUs - 1))

    /** The index of the first point above [atUs]. */
    private fun firstAbove(atUs: Long): Int {
        var low = 0
        var high = pointsUs.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (pointsUs[mid] <= atUs) low = mid + 1 else high = mid
        }
        return low
    }

    companion object {
        private const val MIN_RUN_US = 400_000L
        private const val VARIATION = 0.25
        private const val MS = 1_000L

        /** Cuts on the music's beats, the music starting [offsetUs] into its file, over [lengthUs]. */
        fun beats(grid: BeatGrid, offsetUs: Long, lengthUs: Long): CutGrid =
            closed(grid.beatsUs.map { it - offsetUs }, lengthUs)

        /** Cuts on a steady beat at [bpm] from 0, for music whose beat is weak. */
        fun tempo(bpm: Double, lengthUs: Long): CutGrid {
            require(bpm > 0) { "A tempo is positive" }
            val beatUs = 60_000_000.0 / bpm
            val count = (lengthUs / beatUs).toInt() + 1
            return closed(List(count) { (it * beatUs).roundToLong() }, lengthUs)
        }

        /**
         * Runs of [clipUs] ± 25%, seeded, in whole milliseconds; the last takes what is left, and a
         * remainder under 0.4 s joins the run before it.
         */
        fun free(clipUs: Long, lengthUs: Long, seed: Long): CutGrid {
            require(clipUs > 0) { "A clip length is positive" }
            val rng = Rng(seed)
            val points = ArrayList<Long>()
            var at = 0L
            while (true) {
                val run = (clipUs * (1 + VARIATION * rng.nextSigned()) / MS).roundToLong() * MS
                if (at + run >= lengthUs) break
                at += run
                points += at
            }
            if (points.isNotEmpty() && lengthUs - points.last() < MIN_RUN_US) points.removeAt(points.size - 1)
            return closed(points, lengthUs)
        }

        /** 0, the points strictly inside (0, [lengthUs]), then [lengthUs]. */
        private fun closed(points: List<Long>, lengthUs: Long): CutGrid {
            require(lengthUs > 0) { "An edit has a length" }
            val inside = points.filter { it in 1 until lengthUs }.distinct().sorted()
            return CutGrid((listOf(0L) + inside + lengthUs).toLongArray())
        }
    }
}

/**
 * How many beats one run spans (design §6.3 step 3). The style's table value: its first, or its
 * second on Low when that is larger (Cinematic's 8) or on High when it is smaller (Music Sync's 1);
 * a single value is halved on High. Except for Music Sync, that is then scaled by the power of two
 * nearest the style's own track's beat over this one, within 1..8, so its own track cuts exactly
 * as the table says and faster songs cut every more beats.
 */
fun beatsPerCut(style: AutoEditStyle, intensity: Intensity, beatUs: Long): Int {
    require(beatUs > 0) { "A beat has a length" }
    val values = style.beatsPerCut
    val first = values.first()
    val second = values.getOrNull(1)
    val base = when {
        second != null && intensity == Intensity.LOW && second > first -> second
        second != null && intensity == Intensity.HIGH && second < first -> second
        second != null -> first
        intensity == Intensity.HIGH -> maxOf(1, first / 2)
        else -> first
    }
    if (style == AutoEditStyle.MUSIC_SYNC) return base
    val ownBeatUs = 60_000_000.0 / style.defaultTrack.bpm
    val doublings = (ln(ownBeatUs / beatUs) / ln(2.0)).roundToInt()
    return (base * 2.0.pow(doublings)).roundToInt().coerceIn(1, 8)
}
