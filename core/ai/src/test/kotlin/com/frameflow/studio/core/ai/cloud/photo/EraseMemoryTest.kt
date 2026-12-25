package com.frameflow.studio.core.ai.cloud.photo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EraseMemoryTest {
    @Test
    fun halfTheFreeMemoryMustHoldTheBitmaps() {
        val need = (4000L * 3000 + 3L * 2000 * 2000) * 4 * 2

        assertTrue(EraseMemory.fits(4000, 3000, 2000, 2000, need))
        assertFalse(EraseMemory.fits(4000, 3000, 2000, 2000, need - 1))
    }

    @Test
    fun aHugePhotoDoesNotOverflow() = assertFalse(EraseMemory.fits(50_000, 50_000, 3000, 3000, 512L * 1024 * 1024))
}
