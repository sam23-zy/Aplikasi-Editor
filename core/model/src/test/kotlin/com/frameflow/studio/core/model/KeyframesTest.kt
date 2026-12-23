package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class KeyframesTest {
    private val left = LayerPlacement(centerX = 0f)
    private val right = LayerPlacement(centerX = 1f)

    @Test
    fun noKeyframesGivesTheBase() = assertEquals(right, emptyList<Keyframe>().placementAt(5, right))

    @Test
    fun holdsBeforeTheFirstAndAfterTheLast() {
        val keys = listOf(Keyframe(1_000_000, left), Keyframe(2_000_000, right))
        assertEquals(left, keys.placementAt(0, LayerPlacement()))
        assertEquals(right, keys.placementAt(9_000_000, LayerPlacement()))
    }

    @Test
    fun oneKeyframeHoldsEverywhere() {
        val keys = listOf(Keyframe(1_000_000, left))
        assertEquals(left, keys.placementAt(0, right))
        assertEquals(left, keys.placementAt(5_000_000, right))
    }

    @Test
    fun smoothEasesAQuarterOfTheWayToAFraction() {
        val keys = listOf(Keyframe(0, left), Keyframe(1_000_000, right))
        assertEquals(0.15625f, keys.placementAt(250_000, LayerPlacement()).centerX, 1e-5f)
    }

    @Test
    fun linearIsProportional() {
        val keys = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(1_000_000, right))
        assertEquals(0.25f, keys.placementAt(250_000, LayerPlacement()).centerX, 1e-5f)
    }

    @Test
    fun theEarlierKeyframesEasingShapesTheMove() {
        val keys = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(1_000_000, right, Easing.SMOOTH), Keyframe(2_000_000, left))
        assertEquals(0.25f, keys.placementAt(250_000, LayerPlacement()).centerX, 1e-5f)
        assertEquals(1f - 0.15625f, keys.placementAt(1_250_000, LayerPlacement()).centerX, 1e-5f)
    }

    @Test
    fun scaleTurnAndOpacityMoveToo() {
        val keys = listOf(
            Keyframe(0, LayerPlacement(scale = 1f, rotationDegrees = 0f, opacity = 1f), Easing.LINEAR),
            Keyframe(1_000_000, LayerPlacement(scale = 3f, rotationDegrees = 90f, opacity = 0f)),
        )
        val half = keys.placementAt(500_000, LayerPlacement())
        assertEquals(2f, half.scale, 1e-5f)
        assertEquals(45f, half.rotationDegrees, 1e-4f)
        assertEquals(0.5f, half.opacity, 1e-5f)
    }

    @Test
    fun exactlyOnAKeyframeGivesItsPlacement() {
        val keys = listOf(Keyframe(0, left), Keyframe(1_000_000, right), Keyframe(2_000_000, left))
        assertEquals(right, keys.placementAt(1_000_000, LayerPlacement()))
    }
}
