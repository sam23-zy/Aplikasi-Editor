package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeFormatTest {
    @Test
    fun duration_minutesAndSeconds() {
        assertEquals("1:05", TimeFormat.duration(65_000_000))
        assertEquals("0:00", TimeFormat.duration(400_000))
    }

    @Test
    fun duration_withHours() {
        assertEquals("1:02:05", TimeFormat.duration(3_725_000_000))
    }

    @Test
    fun duration_negativeIsZero() {
        assertEquals("0:00", TimeFormat.duration(-5))
    }

    @Test
    fun timecode_showsFrames() {
        assertEquals("00:01:15", TimeFormat.timecode(1_500_000, fps = 30))
        assertEquals("01:00:00", TimeFormat.timecode(60_000_000, fps = 25))
    }
}
