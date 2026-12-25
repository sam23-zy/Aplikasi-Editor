package com.frameflow.studio.core.media.audio

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes sound as a WAV file: 16-bit mono PCM. */
object WavWriter {
    private const val HEADER_BYTES = 44

    fun write(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataBytes = pcm.size * 2
        val wav = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(header(sampleRate, dataBytes))
            for (sample in pcm) putShort(sample)
        }
        file.outputStream().use { it.write(wav.array()) }
    }

    /** The size of the file [write] makes for [samples] samples. */
    fun sizeOf(samples: Int): Long = HEADER_BYTES + 2L * samples

    /** A WAV [file] written as its sound arrives, without holding it all; [Stream.close] fills in its sizes. */
    fun open(file: File, sampleRate: Int): Stream = Stream(file, sampleRate)

    private fun header(sampleRate: Int, dataBytes: Int): ByteArray =
        ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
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
        }.array()

    class Stream internal constructor(private val file: File, sampleRate: Int) : Closeable {
        private val out = BufferedOutputStream(FileOutputStream(file), BUFFER_BYTES)
        private val bytes = ByteBuffer.allocate(BUFFER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        private var closed = false

        /** Samples written so far. */
        var samples: Long = 0
            private set

        init {
            try {
                out.write(header(sampleRate, dataBytes = 0))
            } catch (e: Exception) {
                out.close()
                throw e
            }
        }

        fun write(pcm: ShortArray, offset: Int, count: Int) {
            check(!closed) { "Already closed" }
            require(offset >= 0 && count >= 0 && offset + count <= pcm.size)
            var at = offset
            while (at < offset + count) {
                bytes.clear()
                val n = minOf(offset + count - at, BUFFER_BYTES / 2)
                for (i in at until at + n) bytes.putShort(pcm[i])
                out.write(bytes.array(), 0, n * 2)
                at += n
            }
            samples += count
        }

        override fun close() {
            if (closed) return
            closed = true
            out.close()
            val dataBytes = samples * 2
            RandomAccessFile(file, "rw").use { wav ->
                val size = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                wav.seek(4)
                wav.write(size.putInt(0, (HEADER_BYTES - 8 + dataBytes).toInt()).array())
                wav.seek(40)
                wav.write(size.putInt(0, dataBytes.toInt()).array())
            }
        }

        private companion object {
            const val BUFFER_BYTES = 64 * 1024
        }
    }
}
