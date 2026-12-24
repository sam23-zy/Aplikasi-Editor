package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.plan.PlanMusic
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Times a template's beats on the edit's timeline (design §9), so a template follows any music.
 *
 * With music, beat 0 is where the music starts and each whole beat after it is the next beat of
 * the music's grid, shifted to the edit's time; times between beats interpolate, and past the
 * grid's last beat they go on at its tempo. A beat less than half a beat after the one before
 * counts as that one, so no slot is cut to a sliver. A grid with no beats, or a weak one, keeps
 * its tempo from the start, as Auto Edit does. Without music, the template's own tempo times it.
 */
class BeatClock(music: PlanMusic?, tempoBpm: Float) {
    private val beatUs: Double
    private val anchorsUs: LongArray

    init {
        val grid = music?.grid?.takeIf { it.bpm > 0 }
        if (music == null || grid == null) {
            beatUs = MICROS_PER_MINUTE / (tempoBpm.takeIf { it.isFinite() && it > 0f } ?: FALLBACK_BPM)
            anchorsUs = longArrayOf(0)
        } else {
            beatUs = MICROS_PER_MINUTE / grid.bpm
            val anchors = arrayListOf(0L)
            if (!grid.isWeak) {
                for (beatAtUs in grid.beatsUs.sorted()) {
                    val atUs = beatAtUs - music.startUs
                    if (atUs - anchors.last() >= beatUs / 2) anchors += atUs
                }
            }
            anchorsUs = anchors.toLongArray()
        }
    }

    /** The time of [beat] from the start of the edit; beats before 0 are at 0. */
    fun timeUs(beat: Double): Long {
        val at = beat.coerceAtLeast(0.0)
        val last = anchorsUs.size - 1
        if (at >= last) return (anchorsUs[last] + (at - last) * beatUs).roundToLong()
        val index = floor(at).toInt()
        val fraction = at - index
        return (anchorsUs[index] + fraction * (anchorsUs[index + 1] - anchorsUs[index])).roundToLong()
    }

    private companion object {
        const val MICROS_PER_MINUTE = 60_000_000.0
        const val FALLBACK_BPM = 120f
    }
}
