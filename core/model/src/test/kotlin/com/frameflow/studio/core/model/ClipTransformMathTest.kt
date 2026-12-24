package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ClipTransformMathTest {
    private fun assertPoint(expectedX: Float, expectedY: Float, actual: FloatArray, message: String) {
        assertEquals(expectedX, actual[0], 1e-5f, "$message (x)")
        assertEquals(expectedY, actual[1], 1e-5f, "$message (y)")
    }

    @Test
    fun shownPointFollowsTurnsFlipsAndCrop() {
        assertPoint(0.25f, 0.75f, ClipTransform().shownPoint(0.25f, 0.75f), "no transform")
        assertPoint(1f, 0f, ClipTransform(rotationDegrees = 90).shownPoint(0f, 0f), "a quarter turn")
        assertPoint(0.8f, 0.5f, ClipTransform(flipHorizontal = true).shownPoint(0.2f, 0.5f), "a mirror")
        assertPoint(0.5f, 0.5f, ClipTransform(crop = CropRect(left = 0.5f)).shownPoint(0.75f, 0.5f), "a crop")
        assertPoint(0.25f, 0.4f, ClipTransform(flipVertical = true).shownPoint(0.25f, 0.6f), "a vertical mirror")
        assertPoint(0.75f, 0.9f, ClipTransform(rotationDegrees = 180).shownPoint(0.25f, 0.1f), "a half turn")
        assertPoint(0.1f, 0.75f, ClipTransform(rotationDegrees = 270).shownPoint(0.25f, 0.1f), "three quarter turns")

        // The same numbers PhotoGeometry.framePoint gives for a photo stored upright (0°).
        val turnedAndCropped = ClipTransform(rotationDegrees = 90, crop = CropRect(right = 0.5f))
        assertPoint(1f, 0.25f, turnedAndCropped.shownPoint(0.25f, 0.5f), "turned and cropped")
        assertPoint(1.6f, 0.8f, turnedAndCropped.shownPoint(0.8f, 0.2f), "cropped away")
    }

    @Test
    fun shownAspectSwapsForQuarterTurns() {
        assertEquals(4f / 3f, ClipTransform().shownAspect(4000, 3000), 1e-5f)
        assertEquals(0.75f, ClipTransform(rotationDegrees = 90).shownAspect(4000, 3000), 1e-5f)
        assertEquals(0.375f, ClipTransform(rotationDegrees = 90, crop = CropRect(right = 0.5f)).shownAspect(4000, 3000), 1e-5f)
        assertEquals(4f / 3f, ClipTransform(rotationDegrees = 180).shownAspect(4000, 3000), 1e-5f)
    }
}
