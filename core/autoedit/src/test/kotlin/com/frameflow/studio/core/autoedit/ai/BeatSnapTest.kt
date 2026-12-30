package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import kotlin.test.Test
import kotlin.test.assertEquals

class BeatSnapTest {
    /** A beat every 0.5 s from the file's start, a downbeat every 2 s. */
    private val grid = BeatGrid.exact(120.0, 40).copy(confidence = 0.8f)
    private val assets = mutableMapOf<String, MediaAsset>()

    private fun photoClip(seconds: Double, transition: TransitionKind? = null): Clip {
        val asset = photo().asset
        assets[asset.id] = asset
        return Clip(
            id = asset.id,
            assetId = asset.id,
            startUs = 0,
            sourceStartUs = 0,
            sourceEndUs = seconds.s,
            transitionIn = transition?.let { Transition(it) },
        )
    }

    private fun main(vararg clips: Clip) = Track(id = "main", kind = TrackKind.MAIN, clips = clips.toList()).packed()

    private fun cuts(track: Track) = track.clips.drop(1).map { it.startUs + (it.transitionIn?.durationUs ?: 0) / 2 }

    @Test
    fun cutsMoveToTheNearestBeat() {
        val snapped = BeatSnap.snap(main(photoClip(2.1), photoClip(2.4), photoClip(3.2)), assets, grid, 0)

        assertEquals(listOf(2.s, 4.5.s), cuts(snapped))
        assertEquals(8.s, snapped.endUs) // it was 7.7 s
    }

    @Test
    fun theEndOutOfReachStays() {
        // 7.0 s is a whole second from both bar ends, 6 s and 8 s.
        val snapped = BeatSnap.snap(main(photoClip(2.0), photoClip(2.5), photoClip(2.5)), assets, grid, 0)

        assertEquals(listOf(2.s, 4.5.s), cuts(snapped))
        assertEquals(7.s, snapped.endUs)
    }

    @Test
    fun musicStartShiftsTheBeats() {
        val later = grid.copy(beatsUs = grid.beatsUs.map { it + 0.3.s }, downbeatsUs = grid.downbeatsUs.map { it + 0.3.s })

        val snapped = BeatSnap.snap(main(photoClip(2.1), photoClip(2.4), photoClip(3.2)), assets, later, 0.3.s)

        assertEquals(listOf(2.s, 4.5.s), cuts(snapped))
        assertEquals(8.s, snapped.endUs)
    }

    @Test
    fun aCutWithATransitionIsItsMiddle() {
        // Packed, the dissolve runs 1.6–2.1 s, so the cut is at 1.85 s; the beat at 2.0 s is nearest.
        val snapped = BeatSnap.snap(main(photoClip(2.1), photoClip(2.0, TransitionKind.DISSOLVE)), assets, grid, 0)

        assertEquals(1.75.s, snapped.clips[1].startUs)
        assertEquals(listOf(2.s), cuts(snapped))
    }

    @Test
    fun aCutTheFootageCantReachStays() {
        val footage = video(durationUs = 10.s).asset
        assets[footage.id] = footage
        val ending = Clip(id = "v", assetId = footage.id, startUs = 0, sourceStartUs = 7.6.s, sourceEndUs = 10.s)

        val snapped = BeatSnap.snap(main(ending, photoClip(2.0)), assets, grid, 0)

        // The beat at 2.5 s needs 0.1 s more than the file has; the one at 2.0 s is too far.
        assertEquals(2.4.s, snapped.clips[0].durationUs)
        assertEquals(10.s, snapped.clips[0].sourceEndUs)
    }

    @Test
    fun aWeakBeatIsNotSnapped() {
        val track = main(photoClip(2.1), photoClip(2.4), photoClip(3.2))

        assertEquals(track, BeatSnap.snap(track, assets, grid.copy(confidence = 0.2f), 0))
    }
}
