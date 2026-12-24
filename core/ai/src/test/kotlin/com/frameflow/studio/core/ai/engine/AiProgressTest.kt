package com.frameflow.studio.core.ai.engine

import kotlin.test.assertEquals
import org.junit.Test

class AiProgressTest {
    @Test
    fun workingPartsShareTheBar() {
        assertEquals(0.375f, AiProgress.Working(0.5f, part = 2, of = 4).overall())
        assertEquals(0.5f, AiProgress.Working(0.5f).overall())
        assertEquals(1f, AiProgress.Working(1f, part = 4, of = 4).overall())
    }

    @Test
    fun downloadingIsItsOwnBar() {
        assertEquals(0f, AiProgress.Downloading(0.4f).overall())
    }

    @Test
    fun overallIsClamped() {
        assertEquals(1f, AiProgress.Working(3f, part = 2, of = 2).overall())
        assertEquals(0f, AiProgress.Working(-1f).overall())
        assertEquals(0f, AiProgress.Working(Float.NaN).overall())
        assertEquals(0f, AiProgress.Working(0.5f, part = 1, of = 0).overall())
    }
}
