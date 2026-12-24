package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import kotlin.test.assertEquals
import org.junit.Test

class BeatClockTest {

    private fun song(grid: BeatGrid, startUs: Long = 0, durationUs: Long = 60_000_000) = PlanMusic(
        asset = MediaAsset(
            id = "song",
            uri = "content://media/audio/1",
            kind = MediaKind.AUDIO,
            displayName = "Song",
            durationUs = durationUs,
            hasAudio = true,
        ),
        grid = grid,
        startUs = startUs,
    )

    @Test
    fun beatsFollowTheMusicGrid() {
        // A beat every 500 ms, then one 100 ms late: the clock keeps to the grid, not to a tempo.
        val beats = listOf(0L, 500_000, 1_000_000, 1_500_000, 2_100_000, 2_600_000, 3_100_000)
        val clock = BeatClock(song(BeatGrid(120.0, beats, listOf(0L), 1f), startUs = 1_000_000), tempoBpm = 90f)

        assertEquals(0L, clock.timeUs(0.0))
        assertEquals(500_000L, clock.timeUs(1.0))
        assertEquals(1_100_000L, clock.timeUs(2.0))
        assertEquals(1_600_000L, clock.timeUs(3.0))
    }

    @Test
    fun halfBeatsInterpolate() {
        val beats = listOf(0L, 500_000, 1_100_000, 1_500_000)
        val clock = BeatClock(song(BeatGrid(120.0, beats, listOf(0L), 1f)), tempoBpm = 120f)

        assertEquals(250_000L, clock.timeUs(0.5))
        assertEquals(800_000L, clock.timeUs(1.5))
        assertEquals(1_200_000L, clock.timeUs(2.25))
    }

    @Test
    fun cutsPastTheSongKeepItsTempo() {
        // Ten beats at 120 BPM end at 4.5 s; later beats still come every 0.5 s.
        val clock = BeatClock(song(BeatGrid.exact(120.0, 10), durationUs = 5_000_000), tempoBpm = 90f)

        assertEquals(4_500_000L, clock.timeUs(9.0))
        assertEquals(4_750_000L, clock.timeUs(9.5))
        assertEquals(7_000_000L, clock.timeUs(14.0))
    }

    @Test
    fun withoutMusicTheTempoTimesTheBeats() {
        assertEquals(2_000_000L, BeatClock(null, tempoBpm = 120f).timeUs(4.0))
        assertEquals(250_000L, BeatClock(null, tempoBpm = 120f).timeUs(0.5))
        assertEquals(Math.round(3 * 60_000_000.0 / 97), BeatClock(null, tempoBpm = 97f).timeUs(3.0))
    }

    @Test
    fun aSilentGridFallsBackToTheTempo() {
        // No beats were found: the grid's own tempo runs from the start of the edit.
        val clock = BeatClock(song(BeatGrid(100.0, emptyList(), emptyList(), 0f), startUs = 2_000_000), tempoBpm = 120f)

        assertEquals(600_000L, clock.timeUs(1.0))
        assertEquals(2_400_000L, clock.timeUs(4.0))
    }

    @Test
    fun aWeakGridKeepsASteadyTempo() {
        // Beats found with little confidence are not followed, as in Auto Edit: the grid's tempo is.
        val beats = listOf(0L, 300_000, 1_100_000, 1_400_000, 2_300_000)
        val clock = BeatClock(song(BeatGrid(120.0, beats, listOf(0L), 0.1f)), tempoBpm = 90f)

        assertEquals(500_000L, clock.timeUs(1.0))
        assertEquals(1_000_000L, clock.timeUs(2.0))
    }

    @Test
    fun aBeatJustAfterTheStartCountsAsBeatZero() {
        // The edit starts 0.1 s before a beat: that beat is beat 0, so no slot is cut to 0.1 s.
        val clock = BeatClock(song(BeatGrid.exact(120.0, 16), startUs = 1_400_000), tempoBpm = 120f)

        assertEquals(0L, clock.timeUs(0.0))
        assertEquals(600_000L, clock.timeUs(1.0))
        assertEquals(1_100_000L, clock.timeUs(2.0))
    }
}
