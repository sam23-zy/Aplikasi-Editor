package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class CutGridTest {

    @Test
    fun beatsPerCutFollowStyleAndTempo() {
        assertEquals(4, beatsPerCut(AutoEditStyle.TRAVEL, Intensity.MEDIUM, beatUs(104.0)))
        assertEquals(8, beatsPerCut(AutoEditStyle.TRAVEL, Intensity.MEDIUM, beatUs(208.0)))
        assertEquals(2, beatsPerCut(AutoEditStyle.TRAVEL, Intensity.HIGH, beatUs(104.0)))
        assertEquals(2, beatsPerCut(AutoEditStyle.TRAVEL, Intensity.MEDIUM, beatUs(52.0)))
        assertEquals(8, beatsPerCut(AutoEditStyle.CINEMATIC, Intensity.LOW, beatUs(84.0)))
        assertEquals(4, beatsPerCut(AutoEditStyle.CINEMATIC, Intensity.HIGH, beatUs(84.0)))
        assertEquals(2, beatsPerCut(AutoEditStyle.MUSIC_SYNC, Intensity.MEDIUM, beatUs(84.0)))
        assertEquals(2, beatsPerCut(AutoEditStyle.MUSIC_SYNC, Intensity.LOW, beatUs(160.0)))
        assertEquals(1, beatsPerCut(AutoEditStyle.MUSIC_SYNC, Intensity.HIGH, beatUs(126.0)))
        assertEquals(1, beatsPerCut(AutoEditStyle.FAST_MONTAGE, Intensity.MEDIUM, beatUs(150.0)))
        assertEquals(1, beatsPerCut(AutoEditStyle.FAST_MONTAGE, Intensity.HIGH, beatUs(60.0)))
        assertEquals(8, beatsPerCut(AutoEditStyle.MEMORIES, Intensity.MEDIUM, beatUs(200.0)))
    }

    @Test
    fun strongGridCutsOnBeats() {
        val beats = BeatGrid(120.0, List(40) { it * 500_000L }, emptyList(), confidence = 0.9f)

        val grid = CutGrid.beats(beats, offsetUs = 250_000, lengthUs = 10_000_000)

        val inside = grid.pointsUs.toList().drop(1).dropLast(1)
        assertEquals(beats.beatsUs.map { it - 250_000 }.filter { it in 1 until 10_000_000 }, inside)
        assertEquals(0L, grid.pointsUs.first())
        assertEquals(10_000_000L, grid.pointsUs.last())
    }

    @Test
    fun tempoGridStepsEveryBeat() {
        val grid = CutGrid.tempo(bpm = 100.0, lengthUs = 3_000_000)

        assertContentEquals(longArrayOf(0, 600_000, 1_200_000, 1_800_000, 2_400_000, 3_000_000), grid.pointsUs)
    }

    @Test
    fun freeGridVariesWithinAQuarter() {
        val grid = CutGrid.free(clipUs = 2_500_000, lengthUs = 30_000_000, seed = 1)

        val runs = grid.pointsUs.toList().zipWithNext { a, b -> b - a }
        assertTrue(runs.dropLast(1).all { it in 1_875_000L..3_125_000L }, "runs $runs")
        assertTrue(runs.all { it % 1_000 == 0L && it >= 400_000 })
        assertEquals(30_000_000L, grid.pointsUs.last())
        assertTrue(runs.toSet().size > 3, "runs $runs do not vary")
        assertContentEquals(grid.pointsUs, CutGrid.free(2_500_000, 30_000_000, seed = 1).pointsUs)
        assertFalse(grid.pointsUs.contentEquals(CutGrid.free(2_500_000, 30_000_000, seed = 2).pointsUs))
    }

    @Test
    fun aShortRemainderJoinsTheRunBeforeIt() {
        for (seed in 0L until 50L) {
            val runs = CutGrid.free(clipUs = 800_000, lengthUs = 9_000_000, seed = seed).pointsUs.toList().zipWithNext { a, b -> b - a }
            assertTrue(runs.last() >= 400_000, "seed $seed ends with ${runs.last()}")
        }
    }

    @Test
    fun stepsFloorAndCeilFindTheirPoints() {
        val grid = CutGrid(longArrayOf(0, 500, 1_000, 1_500, 2_000))

        assertEquals(1_000L, grid.next(0, 2))
        assertEquals(1_000L, grid.next(700, 1))
        assertEquals(1_500L, grid.next(1_000, 1))
        assertNull(grid.next(1_500, 2))
        assertEquals(1_500L, grid.floor(1_700, afterUs = 1_000))
        assertNull(grid.floor(1_400, afterUs = 1_000))
        assertEquals(1_000L, grid.floor(1_000, afterUs = 0))
        assertEquals(1_500L, grid.ceil(1_200))
        assertEquals(1_500L, grid.ceil(1_500))
        assertNull(grid.ceil(2_001))
    }

    private fun beatUs(bpm: Double) = Math.round(60_000_000.0 / bpm)
}
