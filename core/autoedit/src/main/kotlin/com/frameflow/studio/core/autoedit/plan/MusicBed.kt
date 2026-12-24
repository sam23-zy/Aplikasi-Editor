package com.frameflow.studio.core.autoedit.plan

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

    /**
     * The music under the whole edit of [lengthUs], from where it starts, at [volume], fading out
     * over a bar or 1.5 s, whichever is shorter. It never reads past the file.
     */
    fun track(music: PlanMusic, lengthUs: Long, volume: Float, newId: () -> String): Track {
        val barUs = (BEATS_PER_BAR * MICROS_PER_MINUTE / music.grid.bpm).roundToLong()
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
}
