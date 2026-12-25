package com.frameflow.studio.core.ai.cloud.photo

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class UpscaleRulesTest {
    @Test
    fun upscaleTakesUpTo1MegapixelWithSidesFrom32To1536() {
        assertTrue(UpscaleRules.canUpscale(1024, 1024))
        assertFalse(UpscaleRules.canUpscale(1025, 1024))
        assertTrue(UpscaleRules.canUpscale(1536, 600))
        assertFalse(UpscaleRules.canUpscale(1600, 500))
        assertFalse(UpscaleRules.canUpscale(31, 100))
        assertTrue(UpscaleRules.canUpscale(32, 32))
        assertFalse(UpscaleRules.canUpscale(0, 0))
    }

    @Test
    fun enhanceTakesUpTo1MegapixelAtLeast64AndAtMostTwoAndAHalfToOne() {
        assertTrue(UpscaleRules.canEnhance(64, 64))
        assertFalse(UpscaleRules.canEnhance(63, 100))
        assertFalse(UpscaleRules.canEnhance(1000, 300))
        assertTrue(UpscaleRules.canEnhance(250, 100))
        assertTrue(UpscaleRules.canEnhance(100, 250))
        assertFalse(UpscaleRules.canEnhance(1100, 1000))
        assertTrue(UpscaleRules.canEnhance(1024, 1024))
    }
}
