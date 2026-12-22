package com.frameflow.studio.core.media.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes sound as a WAV file: 16-bit mono PCM. */
object WavWriter {
    private const val HEADER_BYTES = 44

    fun write(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataBytes = pcm.size * 2
        val wav = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(HEADER_BYTES - 8 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(1) // mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // bytes a second
            putShort(2) // bytes a frame
            putShort(16) // bits a sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
            for (sample in pcm) putShort(sample)
        }
        file.outputStream().use { it.write(wav.array()) }
    }

    /** The size of the file [write] makes for [samples] samples. */
    fun sizeOf(samples: Int): Long = HEADER_BYTES + 2L * samples
}
