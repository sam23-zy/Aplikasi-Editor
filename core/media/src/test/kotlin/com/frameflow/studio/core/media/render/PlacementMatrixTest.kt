package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PlacementMatrixTest {

    @Test
    fun defaultPlacementIsTheIdentity() {
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)

        assertArrayEquals(identity, PlacementMatrix.of(LayerPlacement(), aspect = 9f / 16f), 1e-6f)
        assertArrayEquals(identity, PlacementMatrix.of(LayerPlacement(opacity = 0.3f), aspect = 16f / 9f), 1e-6f)
    }

    @Test
    fun halfScaleAtTheTopLeftQuarter() {
        val matrix = PlacementMatrix.of(LayerPlacement(0.25f, 0.25f, 0.5f), aspect = 4f / 3f)

        assertPoint(-0.5f, 0.5f, matrix, 0f, 0f)
        assertPoint(0f, 1f, matrix, 1f, 1f)
        assertPoint(-1f, 0f, matrix, -1f, -1f)
    }

    @Test
    fun quarterTurnOnAWideFramePutsTheRightEdgeBelow() {
        val matrix = PlacementMatrix.of(LayerPlacement(rotationDegrees = 90f), aspect = 16f / 9f)

        // Turned clockwise: the right edge's middle goes below the centre, as far as it was in pixels.
        assertPoint(0f, -16f / 9f, matrix, 1f, 0f)
        // And the top edge's middle goes to the right.
        assertPoint(9f / 16f, 0f, matrix, 0f, 1f)
    }

    @Test
    fun transformation_readsKeyframesAtTheFramesTime() {
        val clip = Clip(
            "o1",
            "i1",
            startUs = 1_000_000,
            sourceStartUs = 0,
            sourceEndUs = 3_000_000,
            keyframes = listOf(Keyframe(0, LayerPlacement(scale = 1f), Easing.LINEAR), Keyframe(2_000_000, LayerPlacement(scale = 0.5f))),
        )
        val transformation = PlacementTransformation(clip, MediaKind.IMAGE, aspect = 1f)

        assertEquals(0.75f, transformation.getGlMatrixArray(2_000_000)[0], 1e-6f)
        assertEquals(1f, transformation.getGlMatrixArray(0)[0], 1e-6f)
        assertEquals(0.5f, transformation.getGlMatrixArray(9_000_000)[0], 1e-6f)
    }

    @Test
    fun transformation_ofAVideoFollowsItsSourceTime() {
        val clip = Clip(
            "o1",
            "v1",
            startUs = 0,
            sourceStartUs = 2_000_000,
            sourceEndUs = 6_000_000,
            speed = 2f,
            keyframes = listOf(Keyframe(2_000_000, LayerPlacement(centerX = 0f), Easing.LINEAR), Keyframe(6_000_000, LayerPlacement(centerX = 1f))),
        )
        val transformation = PlacementTransformation(clip, MediaKind.VIDEO, aspect = 1f)

        // At 1 s of timeline the clip shows source 4 s: halfway, so centred.
        assertEquals(0f, transformation.getGlMatrixArray(1_000_000)[12], 1e-6f)
    }

    @Test
    fun transformation_isAddedOnlyWhenItMovesSomething() {
        val still = Clip("c1", "v1", 0, 0, 1_000_000)

        assertEquals(false, PlacementTransformation.isNeeded(still))
        assertEquals(true, PlacementTransformation.isNeeded(still.copy(placement = LayerPlacement(scale = 2f))))
        assertEquals(true, PlacementTransformation.isNeeded(still.copy(keyframes = listOf(Keyframe(0, LayerPlacement())))))
        assertEquals("opacity is the compositor's", false, PlacementTransformation.isNeeded(still.copy(placement = LayerPlacement(opacity = 0.5f))))
    }

    private fun assertPoint(expectedX: Float, expectedY: Float, m: FloatArray, x: Float, y: Float) {
        val outX = m[0] * x + m[4] * y + m[12]
        val outY = m[1] * x + m[5] * y + m[13]
        val outW = m[3] * x + m[7] * y + m[15]
        assertEquals("x of ($x, $y)", expectedX, outX / outW, 1e-5f)
        assertEquals("y of ($x, $y)", expectedY, outY / outW, 1e-5f)
    }
}
