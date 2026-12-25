package com.frameflow.studio.core.ai.cloud.photo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EraseTileTest {
    @Test
    fun aSmallBrushGetsA64PixelMargin() =
        assertEquals(TilePlan(PixelRect(936, 536, 1164, 764), 1f), EraseTile.plan(4000, 3000, PixelRect(1000, 600, 1100, 700)))

    @Test
    fun aBigBrushGetsAQuarterOfItsLongSide() = // margin max(64, 0.25 × 400) = 100
        assertEquals(TilePlan(PixelRect(900, 500, 1500, 900), 1f), EraseTile.plan(4000, 3000, PixelRect(1000, 600, 1400, 800)))

    @Test
    fun theMarginStopsAtTheEdges() =
        assertEquals(TilePlan(PixelRect(0, 0, 164, 164), 1f), EraseTile.plan(4000, 3000, PixelRect(0, 0, 100, 100)))

    @Test
    fun aLongThinBrushIsWidenedToTwoAndAHalfToOne() = // margin 750, clamped to (0, 2150, 3750, 3000), then the height grown to 1500 within the photo
        assertEquals(TilePlan(PixelRect(0, 1500, 3750, 3000), 1f), EraseTile.plan(4000, 3000, PixelRect(0, 2900, 3000, 2950)))

    @Test
    fun aTallThinBrushIsWidenedAroundItsMiddle() = // margin 250, (1740, 250, 2260, 1750): the width grown to 600 around x = 2000
        assertEquals(TilePlan(PixelRect(1700, 250, 2300, 1750), 1f), EraseTile.plan(4000, 3000, PixelRect(1990, 500, 2010, 1500)))

    @Test
    fun aBigTileIsScaledUnderTheLimit() {
        val plan = EraseTile.plan(6000, 4000, PixelRect(0, 0, 6000, 4000))!!

        assertEquals(PixelRect(0, 0, 6000, 4000), plan.rect)
        assertTrue(plan.scale < 1f)
        assertTrue((plan.rect.width * plan.scale).toInt() * (plan.rect.height * plan.scale).toInt() <= EraseTile.MAX_PIXELS)
        assertTrue(plan.sentWidth.toLong() * plan.sentHeight <= EraseTile.MAX_PIXELS)
        assertTrue(plan.sentWidth <= plan.sentHeight * EraseTile.MAX_ASPECT && plan.sentHeight <= plan.sentWidth * EraseTile.MAX_ASPECT)
    }

    @Test
    fun theSentTileKeepsTheAspectLimitAfterScaling() {
        val plan = EraseTile.plan(12_000, 4800, PixelRect(0, 0, 12_000, 4800))!!

        assertTrue(plan.sentWidth.toLong() * plan.sentHeight <= EraseTile.MAX_PIXELS)
        assertTrue(plan.sentWidth <= plan.sentHeight * EraseTile.MAX_ASPECT)
        assertTrue(plan.sentHeight >= EraseTile.MIN_SIDE)
    }

    @Test
    fun aPanoramaBrushedEndToEndCannotBeSent() = assertNull(EraseTile.plan(10_000, 1000, PixelRect(0, 400, 10_000, 600)))

    @Test
    fun aPhotoUnder64IsRefused() = assertNull(EraseTile.plan(50, 50, PixelRect(10, 10, 20, 20)))
}
