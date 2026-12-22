package com.frameflow.studio.core.media.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WavWriterTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun headerDescribesTheData() {
        val file = folder.newFile("sound.wav")

        WavWriter.write(file, shortArrayOf(1, -2, 300), sampleRate = 48_000)

        val bytes = file.readBytes()
        assertEquals(44 + 6, bytes.size)
        val wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", wav.text(4))
        assertEquals(36 + 6, wav.int)
        assertEquals("WAVE", wav.text(4))
        assertEquals("fmt ", wav.text(4))
        assertEquals(16, wav.int)
        assertEquals(1.toShort(), wav.short) // PCM
        assertEquals(1.toShort(), wav.short) // mono
        assertEquals(48_000, wav.int)
        assertEquals(96_000, wav.int) // bytes a second
        assertEquals(2.toShort(), wav.short) // bytes a frame
        assertEquals(16.toShort(), wav.short)
        assertEquals("data", wav.text(4))
        assertEquals(6, wav.int)
        assertEquals(listOf<Short>(1, -2, 300), List(3) { wav.short })
    }

    private fun ByteBuffer.text(length: Int): String = String(ByteArray(length).also { get(it) }, Charsets.US_ASCII)
}
