package com.frameflow.studio.feature.editor.timeline

import com.frameflow.studio.core.model.Clip
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class TimelineGeometryTest {
    private val hundred = TimelineScale(100f)

    private fun clip(id: String, startUs: Long, lengthUs: Long, speed: Float = 1f, sourceStartUs: Long = 0) =
        Clip(id, "a", startUs, sourceStartUs, sourceStartUs + (lengthUs * speed).toLong(), speed)

    @Test
    fun scale_convertsBothWays() {
        assertEquals(150f, hundred.toPx(1_500_000))
        assertEquals(1_500_000L, hundred.toUs(150f))
    }

    @Test
    fun zoom_isClamped() {
        assertEquals(TimelineScale(2_000f), TimelineScale(1_000f).zoomedBy(10f))
        assertEquals(TimelineScale(8f), TimelineScale(10f).zoomedBy(0.1f))
        assertEquals(TimelineScale(150f), hundred.zoomedBy(1.5f))
    }

    @Test
    fun fitting_showsTheWholeProjectIn80Percent() {
        assertEquals(TimelineScale(80f), TimelineScale.fitting(10_000_000, widthPx = 1_000f))
        assertEquals(TimelineScale(TimelineScale.DEFAULT_PX_PER_SECOND), TimelineScale.fitting(0, widthPx = 1_000f))
        assertEquals(TimelineScale(TimelineScale.MIN_PX_PER_SECOND), TimelineScale.fitting(7_200_000_000, widthPx = 1_000f))
    }

    @Test
    fun snap_pullsAnEdgeToThePlayheadWithinTheThreshold() {
        assertEquals(5_000_000L, snapToPlayhead(5_050_000, playheadUs = 5_000_000, hundred, thresholdPx = 8f))
        assertEquals(5_000_000L, snapToPlayhead(4_950_000, playheadUs = 5_000_000, hundred, thresholdPx = 8f))
        assertEquals(5_100_000L, snapToPlayhead(5_100_000, playheadUs = 5_000_000, hundred, thresholdPx = 8f))
    }

    @Test
    fun dropIndex_usesClipMidpoints() {
        val clips = listOf(clip("a", 0, 2_000_000), clip("b", 2_000_000, 2_000_000), clip("c", 4_000_000, 2_000_000))

        assertEquals(1, dropIndex(clips, draggedIndex = 0, dragCentreUs = 3_500_000))
        assertEquals(2, dropIndex(clips, draggedIndex = 0, dragCentreUs = 5_500_000))
        assertEquals(0, dropIndex(clips, draggedIndex = 2, dragCentreUs = 500_000))
        assertEquals(0, dropIndex(clips, draggedIndex = 0, dragCentreUs = 1_000_000))
    }

    @Test
    fun rulerStep_keepsLabelsApart() {
        assertEquals(1_000_000L, rulerStepUs(hundred, minSpacingPx = 60f))
        assertEquals(10_000_000L, rulerStepUs(TimelineScale(10f), minSpacingPx = 60f))
        assertEquals(100_000L, rulerStepUs(TimelineScale(2_000f), minSpacingPx = 60f))
        assertEquals(600_000_000L, rulerStepUs(TimelineScale(8f), minSpacingPx = 100_000f))
    }

    @Test
    fun filmstripTiles_coverOnlyTheVisiblePart() {
        val tiles = filmstripTiles(clip("a", 0, 10_000_000), hundred, tileWidthPx = 50f, visibleFromPx = 200f, visibleToPx = 400f)

        assertEquals(listOf(4, 5, 6, 7), tiles.map { it.index })
        assertEquals(FrameTile(index = 4, startPx = 200f, widthPx = 50f, sourceTimeUs = 2_200_000), tiles.first())
    }

    @Test
    fun filmstripTiles_followSpeedAndTrim() {
        // 4 s on the timeline from 2x media starting at 10 s.
        val fast = clip("a", 0, 4_000_000, speed = 2f, sourceStartUs = 10_000_000)

        val tiles = filmstripTiles(fast, hundred, tileWidthPx = 50f, visibleFromPx = 0f, visibleToPx = 1_000f)

        assertEquals(8, tiles.size)
        assertEquals(10_400_000L, tiles[0].sourceTimeUs)
        assertEquals(FrameTile(index = 7, startPx = 350f, widthPx = 50f, sourceTimeUs = 17_400_000), tiles.last())
    }

    @Test
    fun filmstripTiles_lastTileStopsAtTheClipEnd() {
        val tiles = filmstripTiles(clip("a", 0, 1_200_000), hundred, tileWidthPx = 50f, visibleFromPx = 0f, visibleToPx = 1_000f)

        assertEquals(listOf(50f, 50f, 20f), tiles.map { it.widthPx })
    }

    @Test
    fun filmstripTiles_forAHugeClipStayFew() {
        val twoHours = clip("a", 0, 7_200_000_000)
        val scale = TimelineScale(TimelineScale.MAX_PX_PER_SECOND)

        val tiles = filmstripTiles(twoHours, scale, tileWidthPx = 50f, visibleFromPx = 7_000_000f, visibleToPx = 7_001_080f)

        assertTrue(tiles.size <= 23, "${tiles.size} tiles")
        assertTrue(tiles.all { it.sourceTimeUs in 3_499_000_000..3_501_000_000 })
    }

    @Test
    fun filmstripTiles_outsideTheClipAreNone() {
        val tiles = filmstripTiles(clip("a", 0, 1_000_000), hundred, tileWidthPx = 50f, visibleFromPx = 500f, visibleToPx = 900f)

        assertEquals(emptyList(), tiles)
    }
}
