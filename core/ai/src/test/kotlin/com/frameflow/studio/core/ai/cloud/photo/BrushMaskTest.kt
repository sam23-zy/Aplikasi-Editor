package com.frameflow.studio.core.ai.cloud.photo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushMaskTest {
    private fun ByteArray.at(x: Int, y: Int, width: Int = 100): Int = this[y * width + x].toInt() and 0xFF

    private fun dot(x: Float, y: Float, radius: Float, erase: Boolean = false) = BrushStroke(listOf(BrushPoint(x, y)), radius, erase)

    @Test
    fun aDotPaintsACircle() {
        val mask = BrushMask.render(listOf(dot(0.5f, 0.5f, 0.1f)), 100, 100)

        assertEquals(255, mask.at(50, 50))
        assertEquals(255, mask.at(59, 50))
        assertEquals(255, mask.at(60, 50))
        assertEquals(0, mask.at(62, 50))
        assertEquals(0, mask.at(0, 0))
    }

    @Test
    fun theRadiusIsAFractionOfTheLongSide() {
        val mask = BrushMask.render(listOf(dot(0.5f, 0.5f, 0.05f)), 200, 100)

        assertEquals(255, mask.at(110, 50, width = 200))
        assertEquals(0, mask.at(111, 50, width = 200))
        assertEquals(255, mask.at(100, 60, width = 200))
        assertEquals(0, mask.at(100, 61, width = 200))
    }

    @Test
    fun aLineHasNoGaps() {
        val mask = BrushMask.render(listOf(BrushStroke(listOf(BrushPoint(0.1f, 0.5f), BrushPoint(0.9f, 0.5f)), 0.02f, false)), 100, 100)

        assertTrue((10..90).all { mask.at(it, 50) == 255 })
        assertEquals(0, mask.at(50, 53))
    }

    @Test
    fun theEraserTakesTheBrushOff() {
        val mask = BrushMask.render(listOf(dot(0.5f, 0.5f, 0.1f), dot(0.5f, 0.5f, 0.05f, erase = true)), 100, 100)

        assertEquals(0, mask.at(50, 50))
        assertEquals(255, mask.at(58, 50))
    }

    @Test
    fun aLaterBrushPaintsOverTheEraser() {
        val mask = BrushMask.render(listOf(dot(0.5f, 0.5f, 0.1f, erase = true), dot(0.5f, 0.5f, 0.1f)), 100, 100)

        assertEquals(255, mask.at(50, 50))
    }

    @Test
    fun boundsCoverWhatIsBrushed() {
        val mask = BrushMask.render(listOf(dot(0.5f, 0.5f, 0.1f)), 100, 100)

        assertEquals(PixelRect(40, 40, 61, 61), BrushMask.bounds(mask, 100, 100))
        assertNull(BrushMask.bounds(ByteArray(100 * 100), 100, 100))
    }

    @Test
    fun boundsOfStrokesIgnoreTheEraserAndStayInThePicture() {
        val strokes = listOf(dot(0.5f, 0.5f, 0.1f), dot(0.5f, 0.5f, 0.1f, erase = true), dot(0f, 0f, 0.1f, erase = true))

        assertEquals(PixelRect(40, 40, 61, 61), BrushMask.boundsOf(strokes, 100, 100))
        assertEquals(PixelRect(0, 0, 11, 11), BrushMask.boundsOf(listOf(dot(0f, 0f, 0.1f)), 100, 100))
        assertEquals(PixelRect(30, 40, 71, 61), BrushMask.boundsOf(listOf(BrushStroke(listOf(BrushPoint(0.4f, 0.5f), BrushPoint(0.6f, 0.5f)), 0.1f, false)), 100, 100))
        assertNull(BrushMask.boundsOf(listOf(dot(0.5f, 0.5f, 0.1f, erase = true)), 100, 100))
        assertNull(BrushMask.boundsOf(emptyList(), 100, 100))
    }
}
