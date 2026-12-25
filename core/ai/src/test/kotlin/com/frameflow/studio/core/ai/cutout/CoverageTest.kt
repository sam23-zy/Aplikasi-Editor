package com.frameflow.studio.core.ai.cutout

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class CoverageTest {
    @Test
    fun defaultsMakeASoftEdgeAroundHalf() {
        assertEquals(0.5f, Coverage.alpha(0.5f, Coverage.DEFAULT_FEATHER, Coverage.DEFAULT_EDGE), 1e-5f)
        assertEquals(0f, Coverage.alpha(0.3f, 0.3f, 0f), 1e-5f)
        assertEquals(1f, Coverage.alpha(0.7f, 0.3f, 0f), 1e-5f)
        assertEquals(0.3f, Coverage.DEFAULT_FEATHER)
        assertEquals(0f, Coverage.DEFAULT_EDGE)
    }

    @Test
    fun edgeMovesTheCentre() {
        assertEquals(0.5f, Coverage.alpha(0.1f, 0.3f, 1f), 1e-5f)
        assertEquals(0.5f, Coverage.alpha(0.9f, 0.3f, -1f), 1e-5f)
    }

    @Test
    fun featherWidensTheRamp() {
        val hard = Coverage.alpha(0.6f, 0f, 0f)
        val soft = Coverage.alpha(0.6f, 1f, 0f)

        assertEquals(1f, hard, 1e-5f)
        assertTrue(soft in 0.5f..0.95f, "soft $soft")
    }
}
