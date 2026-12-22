package com.frameflow.studio.feature.editor.crop

import androidx.compose.ui.geometry.Offset
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropGeometryTest {

    private val wide = 16f / 9f

    private fun assertNear(expected: CropRect, actual: CropRect) {
        val pairs = listOf(
            expected.left to actual.left,
            expected.top to actual.top,
            expected.right to actual.right,
            expected.bottom to actual.bottom,
        )
        assertTrue(pairs.all { (e, a) -> abs(e - a) < 1e-4f }, "Expected $expected, was $actual")
    }

    private fun assertShape(expectedAspect: Float, crop: CropRect, frameAspect: Float) {
        val aspect = crop.pixelAspect(frameAspect)
        assertTrue(abs(aspect - expectedAspect) < 1e-3f, "Expected a crop of shape $expectedAspect, was $aspect ($crop)")
    }

    @Test
    fun centeredCrop_isTheLargestCentredRect() {
        assertNear(CropRect(7f / 32, 0f, 25f / 32, 1f), centeredCrop(frameAspect = wide, targetAspect = 1f))
        assertNear(CropRect(0f, 7f / 32, 1f, 25f / 32), centeredCrop(frameAspect = 1f / wide, targetAspect = 1f))
        assertNear(CropRect.Full, centeredCrop(frameAspect = wide, targetAspect = wide))
        // 9:16 from 16:9: a strip 81/256 of the width, in the middle.
        assertNear(CropRect(0.5f - 81f / 512, 0f, 0.5f + 81f / 512, 1f), centeredCrop(wide, 9f / 16f))
    }

    @Test
    fun moved_staysInsideTheFrame() {
        val crop = CropRect(0.2f, 0.2f, 0.6f, 0.6f)

        assertNear(CropRect(0.3f, 0.3f, 0.7f, 0.7f), crop.moved(0.1f, 0.1f))
        assertNear(CropRect(0.6f, 0f, 1f, 0.4f), crop.moved(0.9f, -0.5f))
        assertNear(CropRect(0f, 0.6f, 0.4f, 1f), crop.moved(-3f, 3f))
        assertNear(CropRect.Full, CropRect.Full.moved(0.3f, -0.3f))
    }

    @Test
    fun resized_keepsAMinimumSide() {
        assertNear(CropRect(0.95f, 0.95f, 1f, 1f), CropRect.Full.resized(CropHandle.TOP_LEFT, 2f, 2f, frameAspect = 1f, lockedAspect = null))
        assertNear(CropRect(0f, 0f, 0.05f, 0.05f), CropRect.Full.resized(CropHandle.BOTTOM_RIGHT, -2f, -2f, frameAspect = 1f, lockedAspect = null))
        assertNear(CropRect(0f, 0f, 0.75f, 0.5f), CropRect.Full.resized(CropHandle.BOTTOM_RIGHT, -0.25f, -0.5f, 1f, null))
        // Dragged out past the frame: stops at its edges; the opposite corner stays.
        assertNear(
            CropRect(0.2f, 0f, 1f, 0.6f),
            CropRect(0.2f, 0.2f, 0.6f, 0.6f).resized(CropHandle.TOP_RIGHT, 0.6f, -0.6f, 1f, null),
        )
        assertNear(
            CropRect(0f, 0.2f, 0.6f, 1f),
            CropRect(0.2f, 0.2f, 0.6f, 0.6f).resized(CropHandle.BOTTOM_LEFT, -0.6f, 0.6f, 1f, null),
        )
    }

    @Test
    fun resized_withALockKeepsTheShape() {
        val square = centeredCrop(wide, 1f)

        val smaller = square.resized(CropHandle.BOTTOM_RIGHT, -0.1f, -0.3f, frameAspect = wide, lockedAspect = 1f)
        assertShape(1f, smaller, wide)
        assertEquals(square.left, smaller.left)
        assertEquals(square.top, smaller.top)
        assertTrue(smaller.bottom < 1f)

        // Pulled past the frame, it grows only as far as the frame allows, still square.
        val pulled = smaller.resized(CropHandle.BOTTOM_RIGHT, 0.5f, 0.5f, wide, 1f)
        assertShape(1f, pulled, wide)
        assertTrue(pulled.right <= 1f && pulled.bottom <= 1f)
        assertNear(square, pulled)

        // Pushed past the opposite corner, it stops at the smallest size, still square.
        val tiny = square.resized(CropHandle.TOP_LEFT, 1f, 1f, wide, 1f)
        assertShape(1f, tiny, wide)
        assertEquals(square.right, tiny.right)
        assertEquals(square.bottom, tiny.bottom)
        assertTrue(tiny.isValid, "$tiny")
    }

    @Test
    fun presets_centreTheirShape_freeKeepsTheCrop_originalShowsAll() {
        val cropped = ClipTransform(crop = CropRect(0.1f, 0.2f, 0.5f, 0.9f))

        assertNear(CropRect(7f / 32, 0f, 25f / 32, 1f), cropped.withAspect(CropAspect.R1x1, sourceAspect = wide).crop)
        assertEquals(cropped, cropped.withAspect(CropAspect.FREE, wide))
        assertEquals(CropRect.Full, cropped.withAspect(CropAspect.ORIGINAL, wide).crop)
        // Turned a quarter, the 16:9 picture shows as 9:16: a square takes its full width.
        val turned = ClipTransform(rotationDegrees = 90)
        assertNear(CropRect(0f, 7f / 32, 1f, 25f / 32), turned.withAspect(CropAspect.R1x1, wide).crop)
    }

    @Test
    fun rotating_turnsTheCrop_butKeepsALockedShape() {
        val crop = CropRect(0.1f, 0.2f, 0.5f, 0.9f)

        val free = ClipTransform(crop = crop).rotatedKeeping(CropAspect.FREE, wide)
        assertEquals(ClipTransform(crop = crop).rotatedClockwise(), free)

        // 9:16 of a 16:9 picture; turned, the picture itself is 9:16, so all of it is kept.
        val vertical = ClipTransform().withAspect(CropAspect.R9x16, wide)
        val turned = vertical.rotatedKeeping(CropAspect.R9x16, wide)
        assertEquals(90, turned.rotationDegrees)
        assertNear(CropRect.Full, turned.crop)

        // A square stays square when turned, so it keeps the same part of the picture.
        val square = ClipTransform(crop = CropRect(0f, 0f, 9f / 16, 1f))
        assertEquals(square.rotatedClockwise(), square.rotatedKeeping(CropAspect.R1x1, wide))
    }

    @Test
    fun frameLayer_flipsAsShownAfterTheTurn() {
        assertEquals(FrameLayer(0f, 1f, 1f), frameLayer(ClipTransform()))
        assertEquals(FrameLayer(0f, -1f, 1f), frameLayer(ClipTransform(flipHorizontal = true)))
        // A layer scales before it rotates: after a quarter turn the screen's left-right is the
        // picture's up-down.
        assertEquals(FrameLayer(90f, 1f, -1f), frameLayer(ClipTransform(rotationDegrees = 90, flipHorizontal = true)))
        assertEquals(FrameLayer(270f, -1f, 1f), frameLayer(ClipTransform(rotationDegrees = 270, flipVertical = true)))
        assertEquals(FrameLayer(180f, 1f, -1f), frameLayer(ClipTransform(rotationDegrees = 180, flipVertical = true)))
    }

    @Test
    fun shownAspect_followsTheTurn() {
        assertEquals(wide, shownAspect(wide, rotationDegrees = 0))
        assertEquals(1f / wide, shownAspect(wide, rotationDegrees = 90))
        assertEquals(wide, shownAspect(wide, rotationDegrees = 180))
        assertEquals(1f / wide, shownAspect(wide, rotationDegrees = 270))
    }

    @Test
    fun stillFrameTime_isTheClipAtThePlayhead() {
        // 2..8 s of the media at 2x: 3 s on the timeline from 5 s.
        val clip = Clip("c1", "a1", startUs = 5_000_000, sourceStartUs = 2_000_000, sourceEndUs = 8_000_000, speed = 2f)

        assertEquals(4_000_000, stillFrameTimeUs(clip, playheadUs = 6_000_000))
        assertEquals(2_000_000, stillFrameTimeUs(clip, playheadUs = 0))
        assertTrue(stillFrameTimeUs(clip, playheadUs = 60_000_000) in 7_900_000 until 8_000_000)
    }

    @Test
    fun cropTarget_findsACornerNearTheTouch_elseTheInside() {
        val crop = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        val frame = androidx.compose.ui.geometry.Size(1000f, 500f)
        val reach = 40f

        assertEquals(CropTarget.Corner(CropHandle.TOP_LEFT), cropTarget(crop, Offset(210f, 95f), frame, reach))
        assertEquals(CropTarget.Corner(CropHandle.BOTTOM_RIGHT), cropTarget(crop, Offset(830f, 420f), frame, reach))
        assertEquals(CropTarget.Corner(CropHandle.TOP_RIGHT), cropTarget(crop, Offset(790f, 110f), frame, reach))
        assertEquals(CropTarget.Corner(CropHandle.BOTTOM_LEFT), cropTarget(crop, Offset(170f, 400f), frame, reach))
        assertEquals(CropTarget.Inside, cropTarget(crop, Offset(500f, 250f), frame, reach))
        assertNull(cropTarget(crop, Offset(950f, 250f), frame, reach))
    }
}
