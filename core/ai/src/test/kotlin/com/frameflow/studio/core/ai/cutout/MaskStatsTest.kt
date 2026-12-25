package com.frameflow.studio.core.ai.cutout

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class MaskStatsTest {
    private fun mask(subject: Int) = FloatArray(1_000) { if (it < subject) 0.5f else 0.49f }

    @Test
    fun halfAPercentFindsASubject() {
        assertTrue(MaskStats.subjectFound(mask(5)))
        assertFalse(MaskStats.subjectFound(mask(4)))
        assertFalse(MaskStats.subjectFound(FloatArray(0)))
    }
}
