package com.frameflow.studio.core.media.effects

import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyMathsTest {
    @Test
    fun defaultKeyClearsChromaGreen() = assertEquals(0f, KeyMaths.keyAlpha(0f, 177 / 255f, 64 / 255f, ChromaKey()), 1e-4f)

    @Test
    fun defaultKeyKeepsRedAndSkin() {
        assertEquals(1f, KeyMaths.keyAlpha(1f, 0f, 0f, ChromaKey()), 1e-4f)
        assertTrue(KeyMaths.keyAlpha(224 / 255f, 172 / 255f, 105 / 255f, ChromaKey()) > 0.99f)
    }

    @Test
    fun softnessGivesPartialOpacityBetween() {
        val between = KeyMaths.keyAlpha(0.35f, 0.6f, 0.4f, ChromaKey(softness = 1f))
        assertTrue("$between", between > 0f && between < 1f)
    }

    @Test
    fun strengthWidensWhatIsCleared() {
        val nearGreen = floatArrayOf(0.2f, 0.6f, 0.3f)
        val weak = KeyMaths.keyAlpha(nearGreen[0], nearGreen[1], nearGreen[2], ChromaKey(strength = 0f, softness = 0f))
        val strong = KeyMaths.keyAlpha(nearGreen[0], nearGreen[1], nearGreen[2], ChromaKey(strength = 1f, softness = 0f))
        assertTrue("$weak then $strong", weak == 1f && strong == 0f)
    }

    @Test
    fun spillPullsTheGreenCastOut() {
        val pale = floatArrayOf(0.5f, 0.6f, 0.5f)
        val none = KeyMaths.despill(pale, ChromaKey(spill = 0f))
        val full = KeyMaths.despill(pale, ChromaKey(spill = 1f))
        assertTrue(full[1] - full[0] < none[1] - none[0])
        assertEquals(0.1f, none[1] - none[0], 1e-6f)
    }

    @Test
    fun spillLeavesFarColoursAlone() {
        val red = floatArrayOf(1f, 0f, 0f)
        assertEquals(red.toList(), KeyMaths.despill(red, ChromaKey(spill = 1f)).toList())
    }

    @Test
    fun circleIsOpaqueInsideAndClearOutside() {
        val circle = LayerMask(MaskShape.CIRCLE, width = 0.5f, height = 0.5f, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.5f, 1f, circle), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.05f, 0.05f, 1f, circle), 1e-4f)
    }

    @Test
    fun circleIsRoundOnAWidePicture() {
        // Half the width of a 2:1 picture is as wide as its whole height: a circle, not an ellipse.
        val circle = LayerMask(MaskShape.CIRCLE, width = 0.5f, height = 1f, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.5f + 0.24f, 0.5f, 2f, circle), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.5f + 0.26f, 0.5f, 2f, circle), 1e-4f)
        assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.02f, 2f, circle), 1e-4f)
    }

    @Test
    fun invertSwaps() = assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.5f, 1f, LayerMask(MaskShape.CIRCLE, feather = 0f, invert = true)), 1e-4f)

    @Test
    fun linearKeepsTheTopSide() {
        val line = LayerMask(MaskShape.LINEAR, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.25f, 1f, line), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.75f, 1f, line), 1e-4f)
    }

    @Test
    fun aQuarterTurnKeepsTheRightSide() {
        val line = LayerMask(MaskShape.LINEAR, rotationDegrees = 90f, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.75f, 0.5f, 1f, line), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.25f, 0.5f, 1f, line), 1e-4f)
    }

    @Test
    fun mirrorKeepsABand() {
        val band = LayerMask(MaskShape.MIRROR, height = 0.2f, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.55f, 1f, band), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.8f, 1f, band), 1e-4f)
    }

    @Test
    fun roundnessClearsTheCorner() {
        val box = LayerMask(MaskShape.RECTANGLE, width = 0.6f, height = 0.6f, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.21f, 0.21f, 1f, box), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.21f, 0.21f, 1f, box.copy(roundness = 1f)), 1e-4f)
    }

    @Test
    fun featherSoftensTheEdge() {
        val soft = KeyMaths.maskAlpha(0.5f, 0.5f, 1f, LayerMask(MaskShape.LINEAR, feather = 0.2f))
        assertEquals(0.5f, soft, 1e-3f)
    }

    @Test
    fun maskCentreMovesTheShape() {
        val circle = LayerMask(MaskShape.CIRCLE, centerX = 0.25f, centerY = 0.25f, width = 0.2f, height = 0.2f, feather = 0f)
        assertEquals(1f, KeyMaths.maskAlpha(0.25f, 0.25f, 1f, circle), 1e-4f)
        assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.5f, 1f, circle), 1e-4f)
    }

    @Test
    fun uniformsCarryTheSameMaths() {
        val key = ChromaKey(strength = 0.6f, softness = 0.4f, spill = 0.7f)
        val keyed = KeyMaths.keyUniforms(key)
        assertEquals(0.02f + 0.30f * 0.6f, keyed.edge, 1e-6f)
        assertEquals(keyed.edge + 0.001f + 0.25f * 0.4f, keyed.end, 1e-6f)
        assertEquals(keyed.edge + 0.15f + 0.25f * 0.4f, keyed.spillEnd, 1e-6f)
        val mask = LayerMask(MaskShape.RECTANGLE, width = 0.5f, height = 0.4f, rotationDegrees = 30f, feather = 0.1f, roundness = 0.5f)
        val masked = KeyMaths.maskUniforms(mask, aspect = 2f)
        assertEquals(listOf(1f, 0.4f), masked.size.toList())
        assertEquals(Math.cos(Math.toRadians(-30.0)).toFloat(), masked.turn[0], 1e-6f)
        assertEquals(Math.sin(Math.toRadians(-30.0)).toFloat(), masked.turn[1], 1e-6f)
        assertEquals(0.05f, masked.feather, 1e-6f)
        assertEquals(0.5f * 0.4f / 2f, masked.radius, 1e-6f)
    }
}
