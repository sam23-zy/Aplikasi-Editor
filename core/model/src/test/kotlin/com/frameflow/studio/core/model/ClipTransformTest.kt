package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Quarter values keep every float exact, so plain equality works.
class ClipTransformTest {
    private val leftHalfLowerPart = CropRect(0f, 0.25f, 0.5f, 1f)

    @Test
    fun rotatedClockwise_turnsAndKeepsTheSamePartOfThePicture() {
        val turned = ClipTransform(crop = leftHalfLowerPart).rotatedClockwise()

        assertEquals(ClipTransform(rotationDegrees = 90, crop = CropRect(0f, 0f, 0.75f, 0.5f)), turned)
        assertEquals(
            ClipTransform(crop = leftHalfLowerPart),
            turned.rotatedClockwise().rotatedClockwise().rotatedClockwise(),
        )
    }

    @Test
    fun rotatedClockwise_swapsTheFlips() {
        assertEquals(
            ClipTransform(rotationDegrees = 90, flipVertical = true),
            ClipTransform(flipHorizontal = true).rotatedClockwise(),
        )
        assertEquals(
            ClipTransform(rotationDegrees = 180, flipHorizontal = true),
            ClipTransform(rotationDegrees = 90, flipVertical = true).rotatedClockwise(),
        )
    }

    @Test
    fun flippedHorizontally_mirrorsTheCrop() {
        val flipped = ClipTransform(crop = leftHalfLowerPart).flippedHorizontally()

        assertEquals(ClipTransform(flipHorizontal = true, crop = CropRect(0.5f, 0.25f, 1f, 1f)), flipped)
        assertEquals(ClipTransform(crop = leftHalfLowerPart), flipped.flippedHorizontally())
    }

    @Test
    fun flippedVertically_mirrorsTheCrop() {
        val flipped = ClipTransform(crop = leftHalfLowerPart).flippedVertically()

        assertEquals(ClipTransform(flipVertical = true, crop = CropRect(0f, 0f, 0.5f, 0.75f)), flipped)
        assertEquals(ClipTransform(crop = leftHalfLowerPart), flipped.flippedVertically())
    }

    @Test
    fun identity() {
        assertTrue(ClipTransform().isIdentity)
        assertTrue(CropRect.Full.isFull)
        assertFalse(ClipTransform(rotationDegrees = 270).isIdentity)
        assertFalse(ClipTransform(flipHorizontal = true).isIdentity)
        assertFalse(ClipTransform(flipVertical = true).isIdentity)
        assertFalse(ClipTransform(crop = leftHalfLowerPart).isIdentity)
        assertFalse(leftHalfLowerPart.isFull)
    }
}
