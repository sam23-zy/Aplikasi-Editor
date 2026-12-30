package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Track
import kotlin.math.abs
import kotlin.math.roundToLong

/** Cuts on the beat (design §8, R9): the AI's times move a little so each cut lands as a person would place it. */
internal object BeatSnap {
    const val CUT_SLACK_US = 250_000L
    const val END_SLACK_US = 500_000L

    /**
     * [main] (packed), with each cut moved to the nearest beat within [CUT_SLACK_US] and the end to
     * the nearest bar end within [END_SLACK_US], where the footage allows; unchanged when [grid] is
     * weak.
     *
     * A cut is the middle of the clip's transition. Cuts move one by one from the first, each by
     * lengthening or shortening the clip before it; the end moves through the last clip. A cut the
     * footage can't reach stays where it is.
     */
    fun snap(main: Track, assets: Map<String, MediaAsset>, grid: BeatGrid, musicStartUs: Long): Track {
        if (grid.isWeak || main.clips.isEmpty()) return main
        val beats = grid.beatsUs.map { it - musicStartUs }
        val barEnds = grid.downbeatsUs.map { it - musicStartUs }
        var track = main
        for (index in 1 until track.clips.size) {
            val clip = track.clips[index]
            val cutUs = clip.startUs + (clip.transitionIn?.durationUs ?: 0L) / 2
            track = moved(track, index - 1, cutUs, beats, CUT_SLACK_US, assets)
        }
        return moved(track, track.clips.lastIndex, track.endUs, barEnds, END_SLACK_US, assets)
    }

    /** [track] with clip [index] resized so [atUs] lands on the nearest of [marks] within [slackUs] that it can reach. */
    private fun moved(track: Track, index: Int, atUs: Long, marks: List<Long>, slackUs: Long, assets: Map<String, MediaAsset>): Track {
        val near = marks.filter { abs(it - atUs) <= slackUs }.sortedBy { abs(it - atUs) }
        for (mark in near) {
            val deltaUs = mark - atUs
            if (deltaUs == 0L) return track
            val resized = resized(track.clips[index], deltaUs, assets) ?: continue
            return track.copy(clips = track.clips.toMutableList().also { it[index] = resized }).packed()
        }
        return track
    }

    /**
     * [clip] playing [deltaUs] longer (or shorter): a photo within 0.8–6 s, a video by deltaUs ×
     * speed of source within its file; neither under [AnswerChecker.MIN_SEGMENT_US]. Null when it can't.
     */
    private fun resized(clip: Clip, deltaUs: Long, assets: Map<String, MediaAsset>): Clip? {
        val asset = assets[clip.assetId] ?: return null
        val playedUs = clip.durationUs + deltaUs
        if (asset.kind == MediaKind.IMAGE) {
            if (playedUs !in AnswerChecker.PHOTO_MIN_US..AnswerChecker.PHOTO_MAX_US) return null
            return clip.copy(sourceEndUs = clip.sourceStartUs + playedUs)
        }
        if (playedUs < AnswerChecker.MIN_SEGMENT_US) return null
        val endUs = clip.sourceStartUs + (playedUs * clip.speed.toDouble()).roundToLong()
        // A file of unknown length can't be read past where the clip already ends.
        val lastUs = if (asset.durationUs > 0) asset.durationUs else clip.sourceEndUs
        return if (endUs > lastUs) null else clip.copy(sourceEndUs = endUs)
    }
}
