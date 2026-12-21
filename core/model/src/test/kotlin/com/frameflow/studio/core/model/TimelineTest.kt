package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimelineTest {
    @Test
    fun clipDuration_accountsForSpeed() {
        val clip = Clip("c1", "v1", startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = 4_000_000, speed = 2f)

        assertEquals(2_000_000L, clip.durationUs)
        assertEquals(3_000_000L, clip.endUs)
    }

    @Test
    fun timelineDuration_isTheEndOfTheLongestTrack() {
        val main = Track("main", TrackKind.MAIN, listOf(Clip("c1", "v1", 0, 0, 3_000_000)))
        val overlay = Track("o", TrackKind.OVERLAY, listOf(Clip("c2", "v2", 2_000_000, 0, 5_000_000)))

        assertEquals(7_000_000L, Timeline(listOf(main, overlay)).durationUs)
    }

    @Test
    fun emptyTimeline_hasNoMainTrackAndZeroDuration() {
        val timeline = Timeline()

        assertNull(timeline.mainTrack)
        assertEquals(0L, timeline.durationUs)
    }

    @Test
    fun packed_laysClipsBackToBackFromZero() {
        val track = Track(
            "main",
            TrackKind.MAIN,
            listOf(Clip("c1", "v1", 9_000_000, 0, 1_000_000), Clip("c2", "v2", 500, 1_000_000, 3_000_000)),
        ).packed()

        assertEquals(listOf(0L, 1_000_000L), track.clips.map { it.startUs })
    }
}
