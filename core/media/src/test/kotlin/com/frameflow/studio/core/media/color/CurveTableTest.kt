package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.ToneCurves
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class CurveTableTest {

    @Test
    fun straightLineIsIdentity() {
        val table = CurveTable.curve(ToneCurves.Straight)

        assertEquals(256, table.size)
        table.forEachIndexed { i, v -> assertEquals(i / 255f, v, 1e-6f, "entry $i") }
        assertNull(CurveTable.of(ToneCurves()))
    }

    @Test
    fun passesThroughItsPoints() {
        val points = listOf(CurvePoint(0f, 0.1f), CurvePoint(51 / 255f, 0.5f), CurvePoint(204 / 255f, 0.6f), CurvePoint(1f, 0.9f))
        val table = CurveTable.curve(points)

        assertEquals(0.1f, table[0], 1e-4f)
        assertEquals(0.5f, table[51], 1e-4f)
        assertEquals(0.6f, table[204], 1e-4f)
        assertEquals(0.9f, table[255], 1e-4f)
    }

    @Test
    fun steepPointsDoNotOvershoot() {
        val table = CurveTable.curve(listOf(CurvePoint(0f, 0f), CurvePoint(0.1f, 0.9f), CurvePoint(1f, 1f)))

        table.forEach { assertTrue(it in 0f..1f, "$it out of range") }
        table.toList().zipWithNext().forEachIndexed { i, (a, b) -> assertTrue(b >= a, "falls at $i: $a → $b") }
    }

    @Test
    fun falling_curvesAreAllowedAndStayInRange() {
        val table = CurveTable.curve(listOf(CurvePoint(0f, 1f), CurvePoint(0.5f, 0f), CurvePoint(1f, 1f)))

        assertEquals(1f, table[0], 1e-6f)
        assertEquals(1f, table[255], 1e-6f)
        table.forEach { assertTrue(it in 0f..1f, "$it out of range") }
    }

    @Test
    fun channelsComposeWithMaster() {
        val master = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.75f), CurvePoint(1f, 1f))
        val halve = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 0.5f))
        val table = assertNotNull(CurveTable.of(ToneCurves(master = master, red = halve)))
        val masterOnly = CurveTable.curve(master)

        for (i in listOf(0, 64, 128, 200, 255)) {
            assertEquals(masterOnly[i] * 0.5f, table.red[i], 1e-4f, "red $i")
            assertEquals(masterOnly[i], table.green[i], 1e-4f, "green $i")
            assertEquals(masterOnly[i], table.blue[i], 1e-4f, "blue $i")
        }
    }

    @Test
    fun apply_interpolatesBetweenEntries() {
        val table = assertNotNull(CurveTable.of(ToneCurves(green = listOf(CurvePoint(0f, 1f), CurvePoint(1f, 0f)))))
        val pixel = floatArrayOf(0.3f, 0.3f, 1.4f)

        table.apply(pixel)

        assertEquals(0.3f, pixel[0], 1e-6f)
        assertEquals(0.7f, pixel[1], 1e-6f)
        assertEquals(1f, pixel[2], 1e-6f, "inputs are clamped first")
    }
}
