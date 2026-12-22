package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SrtTest {
    private val typical = "1\r\n00:00:01,000 --> 00:00:02,500\r\nHello\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000\r\nTwo\r\nlines\r\n\r\n"
    private val typicalCues = listOf(Cue(1_000_000, 2_500_000, "Hello"), Cue(3_000_000, 4_000_000, "Two\nlines"))

    @Test
    fun parse_readsATypicalFile() {
        assertEquals(SrtFile(typicalCues, skipped = 0), Srt.parse(typical.toByteArray()))
        assertEquals(SrtFile(typicalCues, skipped = 0), Srt.parse(typical.replace("\r\n", "\n").toByteArray()))
        assertEquals(SrtFile(typicalCues, skipped = 0), Srt.parse(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + typical.toByteArray()))
    }

    @Test
    fun parse_readsUtf16WithBom() {
        val little = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + typical.toByteArray(Charsets.UTF_16LE)
        val big = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + typical.toByteArray(Charsets.UTF_16BE)

        assertEquals(typicalCues, Srt.parse(little).cues)
        assertEquals(typicalCues, Srt.parse(big).cues)
    }

    @Test
    fun parse_fallsBackToWindows1252() {
        val bytes = "1\n00:00:01,000 --> 00:00:02,000\nCaf".toByteArray() + byteArrayOf(0xE9.toByte(), 0x20, 0x80.toByte())

        assertEquals("Café €", Srt.parse(bytes).cues.single().text)
    }

    @Test
    fun parse_toleratesMissingBlankLinesAndIndices() {
        val file = "00:00:01,000 --> 00:00:02,000\nOne\n00:00:02,000 --> 00:00:03,000\nTwo\n3\n00:00:04,000 --> 00:00:05,000\nThree\n\n\n4\n\n00:00:06,000 --> 00:00:07,000\n1999\n\n5\n00:00:08,000 --> 00:00:09,000\nLast"

        assertEquals(
            listOf("One", "Two", "Three", "1999", "Last"),
            Srt.parse(file.toByteArray()).cues.map { it.text },
        )
    }

    @Test
    fun parse_acceptsDotMilliseconds() {
        val file = "1\n0:00:01.500 --> 00:00:02.25\nA\n\n2\n00:01:02,5 --> 01:01:04,000 X1:10 Y1:20\nB"

        assertEquals(
            listOf(Cue(1_500_000, 2_250_000, "A"), Cue(62_500_000, 3_664_000_000, "B").copy(endUs = 62_500_000 + MAX_ITEM_US)),
            Srt.parse(file.toByteArray()).cues,
            "a cue lasts at most ten minutes",
        )
    }

    @Test
    fun parse_stripsTags() {
        val file = "1\n00:00:01,000 --> 00:00:02,000\n{\\an8}<i>Hi</i>\n  <font color=\"#ffffff\">there</font>  \n"

        assertEquals("Hi\nthere", Srt.parse(file.toByteArray()).cues.single().text)
    }

    @Test
    fun parse_skipsAndCountsBadCues() {
        val file = listOf(
            "1\n00:00:01,000 --> 00:00:02,000\n<i></i>\n",
            "2\n00:00:03,000 --> 00:00:03,000\nNo time\n",
            "3\n00:00:05,000 --> 00:00:04,000\nBackwards\n",
            "4\n00:00:06,000 --> 00:00:07,000\n${"x".repeat(301)}\n",
            "5\n00:00:08,000 --> 00:00:09,000\nGood\n",
        ).joinToString("\n")

        assertEquals(SrtFile(listOf(Cue(8_000_000, 9_000_000, "Good")), skipped = 4), Srt.parse(file.toByteArray()))
    }

    @Test
    fun parse_trimsOrJoinsOverlaps() {
        val file = listOf(
            "1\n00:00:05,000 --> 00:00:06,000\nC\n",
            "2\n00:00:01,000 --> 00:00:03,000\nA\n",
            "3\n00:00:02,000 --> 00:00:04,000\nB\n",
            "4\n00:00:05,050 --> 00:00:05,500\nD\n",
            "5\n00:00:08,000 --> 00:00:08,020\nShort\n",
        ).joinToString("\n")

        assertEquals(
            listOf(
                Cue(1_000_000, 2_000_000, "A"),
                Cue(2_000_000, 4_000_000, "B"),
                Cue(5_000_000, 6_000_000, "C\nD"),
                Cue(8_000_000, 8_000_000 + MIN_CLIP_US, "Short"),
            ),
            Srt.parse(file.toByteArray()).cues,
        )
    }

    @Test
    fun parse_keepsBothCuesWhenJoiningWouldBeTooLong() {
        val long = "y".repeat(200)
        val file = "1\n00:00:01,000 --> 00:00:03,000\n$long\n\n2\n00:00:01,020 --> 00:00:02,000\n$long\n"

        assertEquals(
            listOf(Cue(1_000_000, 1_000_000 + MIN_CLIP_US, long), Cue(1_000_000 + MIN_CLIP_US, 2_000_000, long)),
            Srt.parse(file.toByteArray()).cues,
        )
    }

    @Test
    fun parse_keepsAtMostFiveThousandCues() {
        val file = (0 until Srt.MAX_CUES + 2).joinToString("\n") { i -> "${i + 1}\n${time(i * 1_000L)} --> ${time(i * 1_000L + 500)}\nCue $i\n" }

        val parsed = Srt.parse(file.toByteArray())

        assertEquals(Srt.MAX_CUES, parsed.cues.size)
        assertEquals(2, parsed.skipped)
        assertEquals("Cue ${Srt.MAX_CUES - 1}", parsed.cues.last().text)
    }

    @Test
    fun parse_refusesFilesOverTwoMegabytes() {
        assertFailsWith<SrtTooLargeException> { Srt.parse(ByteArray(Srt.MAX_BYTES + 1) { ' '.code.toByte() }) }
        assertEquals(SrtFile(emptyList(), 0), Srt.parse(ByteArray(Srt.MAX_BYTES) { ' '.code.toByte() }))
    }

    @Test
    fun write_usesCrlfAndCommaMilliseconds() {
        val written = Srt.write(
            listOf(Cue(1_000_000, 2_500_999, "Hello"), Cue(3_723_004_000, 3_724_000_000, "Two\n\nlines"), Cue(3_800_000_000, 3_801_000_000, " ")),
        )

        assertEquals(
            "1\r\n00:00:01,000 --> 00:00:02,500\r\nHello\r\n\r\n2\r\n01:02:03,004 --> 01:02:04,000\r\nTwo\r\nlines\r\n\r\n",
            written,
        )
    }

    @Test
    fun writeThenParseRoundTrips() {
        val cues = listOf(Cue(0, 1_000_000, "Zero"), Cue(1_000_000, 2_345_000, "Ünïcödé 🌴\nTwo"), Cue(36_000_000_000, 36_001_000_000, "Ten hours"))

        assertEquals(SrtFile(cues, 0), Srt.parse(Srt.write(cues).toByteArray()))
    }

    private fun time(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1_000 % 60, ms % 1_000)
}
