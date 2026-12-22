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
    @Test
    fun timecode_countsAFrameWhoseStartWasRoundedDown() {
        // Frame 31 at 30 fps starts at 1 033 333.3 µs; rounded to whole microseconds it is still frame 31.
        assertEquals("00:01:01", TimeFormat.timecode(1_033_333, fps = 30))
        assertEquals("00:01:00", TimeFormat.timecode(1_033_332, fps = 30))
        assertEquals("00:00:29", TimeFormat.timecode(999_999, fps = 30))
    }

    @Test
    fun frames_convertBothWays() {
        assertEquals(31L, TimeFormat.frameIndex(1_033_333, fps = 30))
        assertEquals(30L, TimeFormat.frameIndex(1_033_000, fps = 30))
        assertEquals(1_033_333L, TimeFormat.frameStartUs(31, fps = 30))
        assertEquals(966_667L, TimeFormat.frameStartUs(29, fps = 30))
    }

    @Test
    fun parse_readsTimecodesMinutesAndSeconds() {
        assertEquals(2_500_000L, TimeFormat.parse("00:02:15", fps = 30))
        assertEquals(62_000_000L, TimeFormat.parse("1:02", fps = 30))
        assertEquals(12_500_000L, TimeFormat.parse("12.5", fps = 30))
        assertEquals(12_500_000L, TimeFormat.parse(" 12,5 ", fps = 30))
        assertEquals(3_723_133_333L, TimeFormat.parse("1:02:03:04", fps = 30))
        // Seconds snap to the nearest frame.
        assertEquals(1_033_333L, TimeFormat.parse("1.03", fps = 30))
    }

    @Test
    fun parse_refusesWhatIsNotATime() {
        listOf("00:01:30", "1:60", "", "abc", "-1", "1:2:3:4:5", "1::2", "1.2.3", "1e3", "12.").forEach { text ->
            assertEquals(null, TimeFormat.parse(text, fps = 30), text)
        }
    }
}
