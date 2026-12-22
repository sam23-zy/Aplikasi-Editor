package com.frameflow.studio.feature.editor.color

import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.ToneCurves
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class CurveGeometryTest {
    private val straight = ToneCurves.Straight

    @Test
    fun addKeepsOrder() {
        val one = checkNotNull(CurveGeometry.add(straight, 0.5f, 0.7f))
        val two = checkNotNull(CurveGeometry.add(one, 0.25f, 0.1f))

        assertEquals(listOf(CurvePoint(0f, 0f), CurvePoint(0.25f, 0.1f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f)), two)
        assertTrue(ToneCurves.isValidCurve(two))
    }

    @Test
    fun addRefusesNearAnotherPoint() {
        val one = checkNotNull(CurveGeometry.add(straight, 0.5f, 0.5f))

        assertNull(CurveGeometry.add(one, 0.51f, 0.9f))
        assertNull(CurveGeometry.add(one, 0.01f, 0.3f), "too near the black end")
        assertNull(CurveGeometry.add(one, 0.995f, 0.3f), "too near the white end")
        assertEquals(4, CurveGeometry.add(one, 0.53f, 0.9f)?.size)
    }

    @Test
    fun addStopsAtSixteen() {
        var points = straight
        for (i in 1..14) points = checkNotNull(CurveGeometry.add(points, i / 15f, 0.5f))
        assertEquals(ToneCurves.MAX_POINTS, points.size)

        // Halfway between two points, far enough from both: only the count refuses it.
        assertNull(CurveGeometry.add(points, 0.5f, 0.5f))
    }

    @Test
    fun moveStaysBetweenNeighbours() {
        val points = listOf(CurvePoint(0f, 0f), CurvePoint(0.3f, 0.3f), CurvePoint(0.6f, 0.6f), CurvePoint(1f, 1f))

        val right = CurveGeometry.move(points, 1, x = 0.9f, y = 0.5f)
        assertTrue(right[1].x < 0.6f && right[1].x > 0.3f, "x stays below its right neighbour: ${right[1]}")
        assertEquals(0.5f, right[1].y)

        val left = CurveGeometry.move(points, 2, x = 0.1f, y = 1.7f)
        assertTrue(left[2].x > 0.3f && left[2].x < 1f, "x stays above its left neighbour: ${left[2]}")
        assertEquals(1f, left[2].y, "y is clamped")
        assertTrue(ToneCurves.isValidCurve(left) && ToneCurves.isValidCurve(right))
    }

    @Test
    fun endsMoveOnlyVertically() {
        val points = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f))

        assertEquals(CurvePoint(0f, 0.2f), CurveGeometry.move(points, 0, x = 0.3f, y = 0.2f).first())
        assertEquals(CurvePoint(1f, 0f), CurveGeometry.move(points, 2, x = 0.5f, y = -0.4f).last())
    }

    @Test
    fun dragFarOutsideRemovesInnerPointsOnly() {
        assertTrue(CurveGeometry.shouldRemove(1.2f))
        assertTrue(CurveGeometry.shouldRemove(-0.2f))
        assertFalse(CurveGeometry.shouldRemove(1.1f))
        assertFalse(CurveGeometry.shouldRemove(-0.1f))

        val points = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.8f), CurvePoint(1f, 1f))
        assertEquals(straight, CurveGeometry.remove(points, 1))
        assertEquals(points, CurveGeometry.remove(points, 0), "the ends stay")
        assertEquals(points, CurveGeometry.remove(points, 2), "the ends stay")
    }
}
