package com.frameflow.studio.feature.editor.overlay

import androidx.compose.ui.geometry.Offset
import com.frameflow.studio.core.media.effects.KeyMaths
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MaskShape
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** A 1080×1920 frame (portrait), as the stage draws it at one pixel to one. */
class OverlayGeometryTest {
    private val width = 1080f
    private val height = 1920f

    @Test
    fun centreOfAHalfSizeOverlayIsItsPictureCentre() {
        val picture = OverlayGeometry.pictureAt(540f, 960f, width, height, LayerPlacement(scale = 0.5f), pictureAspect = 16f / 9f)

        assertOffset(Offset(0.5f, 0.5f), picture)
    }

    @Test
    fun pointsMapAcrossTheFittedPicture() {
        // A 16:9 picture fits the frame's width: 1080 × 607.5, centred; at half size 540 × 303.75.
        val placement = LayerPlacement(scale = 0.5f)

        assertOffset(Offset(0f, 0f), OverlayGeometry.pictureAt(270f, 960f - 151.875f, width, height, placement, 16f / 9f))
        assertOffset(Offset(1f, 1f), OverlayGeometry.pictureAt(810f, 960f + 151.875f, width, height, placement, 16f / 9f))
        assertOffset(Offset(0.75f, 0.25f), OverlayGeometry.pictureAt(675f, 960f - 75.9375f, width, height, placement, 16f / 9f))
    }

    @Test
    fun pointOutsideThePictureIsNull() {
        val placement = LayerPlacement(scale = 0.5f)

        assertNull(OverlayGeometry.pictureAt(100f, 960f, width, height, placement, 16f / 9f))
        assertNull(OverlayGeometry.pictureAt(540f, 600f, width, height, placement, 16f / 9f))
    }

    @Test
    fun aSquarePictureInAWideFrameLeavesItsLetterboxOutside() {
        // 1920×1080 frame: a square picture fits its height, 1080 wide, from x = 420 to 1500.
        val wide = { x: Float, y: Float -> OverlayGeometry.pictureAt(x, y, 1920f, 1080f, LayerPlacement(), pictureAspect = 1f) }

        assertNull(wide(300f, 540f), "the letterbox at the left")
        assertNull(wide(1600f, 540f), "and at the right")
        assertOffset(Offset(0f, 0.5f), wide(420f, 540f))
        assertOffset(Offset(0.25f, 0.5f), wide(690f, 540f))
    }

    @Test
    fun movedOverlayMapsFromWhereItIs() {
        val placement = LayerPlacement(centerX = 0.25f, centerY = 0.75f, scale = 0.5f)

        assertOffset(Offset(0.5f, 0.5f), OverlayGeometry.pictureAt(270f, 1440f, width, height, placement, 1f))
    }

    @Test
    fun turnedOverlayMapsThroughTheTurn() {
        // Turned a quarter clockwise: the picture's right edge now points down.
        val placement = LayerPlacement(scale = 0.5f, rotationDegrees = 90f)
        // A square picture at half size is 540 × 540; 200 px below the centre is 200/540 of the way to its right edge.
        val below = OverlayGeometry.pictureAt(540f, 1160f, width, height, placement, pictureAspect = 1f)

        assertOffset(Offset(0.5f + 200f / 540f, 0.5f), below)
    }

    @Test
    fun stageAtUndoesPictureAt() {
        val random = Random(7)
        repeat(20) {
            val placement = LayerPlacement(
                centerX = random.nextFloat(),
                centerY = random.nextFloat(),
                scale = 0.3f + random.nextFloat() * 2f,
                rotationDegrees = random.nextFloat() * 360f - 180f,
            )
            val aspect = 0.5f + random.nextFloat() * 2f
            // Off the very edge, where a rounding error could step outside the picture.
            val u = 0.05f + random.nextFloat() * 0.9f
            val v = 0.05f + random.nextFloat() * 0.9f

            val stage = OverlayGeometry.stageAt(u, v, width, height, placement, aspect)
            val back = OverlayGeometry.pictureAt(stage.x, stage.y, width, height, placement, aspect)

            assertOffset(Offset(u, v), back)
        }
    }

    @Test
    fun pictureOfReachesPastTheEdges() {
        val placement = LayerPlacement(scale = 0.5f)

        val left = OverlayGeometry.pictureOf(0f, 960f, width, height, placement, 16f / 9f)

        assertEquals(-0.5f, left.x, 0.001f)
        assertEquals(0.5f, left.y, 0.001f)
    }

    @Test
    fun maskOutlineIsWhereTheMaskIsHalfClear() {
        val aspect = 16f / 9f
        val masks = listOf(
            LayerMask(MaskShape.LINEAR, centerX = 0.4f, centerY = 0.6f, rotationDegrees = 25f),
            LayerMask(MaskShape.MIRROR, height = 0.3f, rotationDegrees = -60f, feather = 0.2f),
            LayerMask(MaskShape.CIRCLE, centerX = 0.3f, width = 0.4f, height = 0.7f, rotationDegrees = 40f),
            LayerMask(MaskShape.RECTANGLE, width = 0.6f, height = 0.4f, rotationDegrees = 15f, roundness = 0.5f, invert = true),
            LayerMask(MaskShape.RECTANGLE, width = 0.3f, height = 0.8f),
        )
        for (mask in masks) {
            // Along each edge, where the stage draws it: on the picture.
            val points = OverlayGeometry.maskOutline(mask, aspect).flatMap { line ->
                line.zipWithNext { from, to -> List(STEPS) { i -> from + (to - from) * (i / STEPS.toFloat()) } }.flatten()
            }.filter { it.x in 0f..1f && it.y in 0f..1f }
            assertTrue(points.size >= 2, "${mask.shape} shows on the picture")
            for (point in points) {
                assertEquals(0.5f, KeyMaths.maskAlpha(point.x, point.y, aspect, mask), 0.02f, "${mask.shape} at $point")
            }
        }
    }

    @Test
    fun closedShapesEndWhereTheyStart() {
        for (shape in listOf(MaskShape.CIRCLE, MaskShape.RECTANGLE)) {
            val line = OverlayGeometry.maskOutline(LayerMask(shape, roundness = 0.3f), 1f).single()
            assertEquals(line.first(), line.last(), "$shape")
        }
        assertEquals(2, OverlayGeometry.maskOutline(LayerMask(MaskShape.MIRROR), 1f).size, "a mirror has two edges")
    }

    private companion object {
        const val STEPS = 200
    }

    private fun assertOffset(expected: Offset, actual: Offset?) {
        assertNotNull(actual)
        assertEquals(expected.x, actual.x, 0.001f, "u")
        assertEquals(expected.y, actual.y, 0.001f, "v")
    }
}
