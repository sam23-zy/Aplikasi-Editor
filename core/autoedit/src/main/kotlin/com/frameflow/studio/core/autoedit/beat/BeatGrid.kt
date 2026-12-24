package com.frameflow.studio.core.autoedit.beat

import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

/**
 * The beat of a piece of music: its tempo, the time of every beat and of every bar's first beat,
 * and how sure the tracker is (0..1). A [isWeak] grid is no steady beat: Auto Edit then follows
 * the tempo alone.
 */
@Serializable
data class BeatGrid(
    val bpm: Double,
    val beatsUs: List<Long>,
    val downbeatsUs: List<Long>,
    val confidence: Float,
) {
    val isWeak: Boolean get() = confidence < WEAK

    /** One beat at [bpm]. */
    val beatUs: Long get() = (MICROS_PER_MINUTE / bpm).roundToLong()

    companion object {
        const val WEAK = 0.3f
        private const val MICROS_PER_MINUTE = 60_000_000.0

        /** The grid of music whose beat is known: [beats] beats at [bpm] from 0, a bar every [beatsPerBar]. */
        fun exact(bpm: Double, beats: Int, beatsPerBar: Int = 4): BeatGrid {
            val times = List(beats) { (it * MICROS_PER_MINUTE / bpm).roundToLong() }
            return BeatGrid(bpm, times, times.filterIndexed { index, _ -> index % beatsPerBar == 0 }, confidence = 1f)
        }
    }
}
