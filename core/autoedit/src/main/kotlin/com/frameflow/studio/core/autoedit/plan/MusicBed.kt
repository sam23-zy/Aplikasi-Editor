package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.withFadesFitted
import kotlin.math.min
import kotlin.math.roundToLong

/** The music under a generated edit, as Auto Edit and the template builder both lay it. */
internal object MusicBed {
    private const val BEATS_PER_BAR = 4
    private const val MICROS_PER_MINUTE = 60_000_000.0
    private const val FADE_US = 1_500_000L
    private const val MIN_PASS_US = 1_000_000L

    /**
     * The music under the whole edit of [lengthUs], from where it starts, at [volume], fading out
     * over a bar or 1.5 s, whichever is shorter. It never reads past the file.
     */
    fun track(music: PlanMusic, lengthUs: Long, volume: Float, newId: () -> String): Track {
        val barUs = barUs(music)
        val clip = Clip(
            id = newId(),
            assetId = music.asset.id,
            startUs = 0,
            sourceStartUs = music.startUs,
            sourceEndUs = min(music.startUs + lengthUs, music.asset.durationUs),
            volume = volume,
            fadeOutUs = min(barUs, FADE_US),
        ).withFadesFitted()
        return Track(id = newId(), kind = TrackKind.AUDIO, clips = listOf(clip))
    }

    /**
     * Like [track], but when the edit outlasts the music from where it starts, the music plays
     * again from there, end to end, until the edit ends, and only the last pass fades out. A last
     * pass under [MIN_PASS_US] is left out, so the music ends with its own ending, not a blip.
     */
    fun repeated(music: PlanMusic, lengthUs: Long, volume: Float, newId: () -> String): Track {
        val passUs = music.asset.durationUs - music.startUs
        if (passUs <= 0 || lengthUs <= passUs) return track(music, lengthUs, volume, newId)
        val clips = ArrayList<Clip>()
        var atUs = 0L
        while (clips.isEmpty() || lengthUs - atUs >= MIN_PASS_US) {
            val playUs = min(passUs, lengthUs - atUs)
            clips += Clip(
                id = newId(),
                assetId = music.asset.id,
                startUs = atUs,
                sourceStartUs = music.startUs,
                sourceEndUs = music.startUs + playUs,
                volume = volume,
            )
            atUs += playUs
        }
        clips[clips.lastIndex] = clips.last().copy(fadeOutUs = min(barUs(music), FADE_US)).withFadesFitted()
        return Track(id = newId(), kind = TrackKind.AUDIO, clips = clips)
    }

    /** The music's beats and bar starts on the edit's timeline, for every pass [repeated] plays before [untilUs]. */
    fun timelineGrid(music: PlanMusic, untilUs: Long): BeatGrid {
        val passUs = music.asset.durationUs - music.startUs
        fun onTimeline(times: List<Long>): List<Long> {
            if (passUs <= 0) return emptyList()
            val inPass = times.map { it - music.startUs }.filter { it in 0 until passUs }
            val laid = ArrayList<Long>()
            var offsetUs = 0L
            while (offsetUs < untilUs) {
                inPass.mapTo(laid) { offsetUs + it }
                offsetUs += passUs
            }
            return laid
        }
        return music.grid.copy(beatsUs = onTimeline(music.grid.beatsUs), downbeatsUs = onTimeline(music.grid.downbeatsUs))
    }

    private fun barUs(music: PlanMusic): Long = (BEATS_PER_BAR * MICROS_PER_MINUTE / music.grid.bpm).roundToLong()
}
