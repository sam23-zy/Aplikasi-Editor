package com.frameflow.studio.core.media.audio

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * Encodes 16-bit PCM to AAC-LC with the phone's encoder and writes it to [output] as an ADTS stream
 * (`audio/aac`): each frame behind its own header, nothing else. [finish] ends the stream; [close]
 * lets the encoder go, dropping what is still in it when the stream was not finished. [output]
 * stays open: it is its owner's to close. Not thread-safe: use it from one thread.
 *
 * @throws IOException when the phone has no AAC encoder for [sampleRate] and [channels].
 */
class AdtsAacWriter(
    private val output: OutputStream,
    private val sampleRate: Int = 16_000,
    private val channels: Int = 1,
    bitrate: Int = 24_000,
) : Closeable {
    private var payload = ByteArray(INITIAL_FRAME_BYTES)
    private var finished = false
    private var closed = false

    init {
        require(AdtsHeader.supports(sampleRate)) { "ADTS has no index for $sampleRate Hz" }
    }

    private val encoder = AacEncoder(sampleRate, channels, bitrate, Framed())

    /** How much sound has been written. */
    val durationUs: Long get() = encoder.durationUs

    /** Encodes the first [count] samples of [samples], interleaved by channel. */
    fun write(samples: ShortArray, count: Int) {
        check(!closed && !finished) { "The stream is finished" }
        encoder.write(samples, count)
    }

    /** Ends the stream: the last frames are written. */
    fun finish() {
        check(!closed && !finished) { "The stream is finished" }
        finished = true
        encoder.finish()
    }

    override fun close() {
        if (closed) return
        closed = true
        encoder.close()
    }

    /** Each frame the encoder gives, behind its header. */
    private inner class Framed : AacEncoder.Frames {
        override fun format(format: MediaFormat) = Unit

        override fun frame(data: ByteBuffer, info: MediaCodec.BufferInfo) {
            val size = data.remaining()
            output.write(AdtsHeader.header(size, sampleRate, channels))
            if (payload.size < size) payload = ByteArray(size)
            data.get(payload, 0, size)
            output.write(payload, 0, size)
        }
    }

    private companion object {
        const val INITIAL_FRAME_BYTES = 2_048
    }
}
