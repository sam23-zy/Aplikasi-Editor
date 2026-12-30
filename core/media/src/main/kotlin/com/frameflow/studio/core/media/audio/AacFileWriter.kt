package com.frameflow.studio.core.media.audio

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Encodes 16-bit PCM to AAC-LC in an MPEG-4 file, block by block, with the phone's encoder. Not
 * thread-safe: use it from one thread.
 *
 * @throws IOException when [output] cannot be written, leaving nothing there.
 */
class AacFileWriter(
    private val output: File,
    sampleRate: Int = 48_000,
    channels: Int = 1,
    bitrate: Int = 128_000,
) {
    private val muxer: MediaMuxer = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var track = -1
    private var muxing = false
    private var closed = false

    private val encoder: AacEncoder = try {
        AacEncoder(sampleRate, channels, bitrate, Muxed())
    } catch (e: IOException) {
        muxer.release()
        output.delete()
        throw e
    }

    /** How much sound has been written. */
    val durationUs: Long get() = encoder.durationUs

    /** Encodes the first [count] samples of [pcm], interleaved by channel. */
    fun write(pcm: ShortArray, count: Int) {
        check(!closed) { "The file is closed" }
        encoder.write(pcm, count)
    }

    /** Finishes the file; how long it is. With nothing written there is no file, and it is 0. */
    fun finish(): Long {
        check(!closed) { "The file is closed" }
        if (encoder.framesQueued == 0L) {
            abort()
            return 0
        }
        try {
            encoder.finish()
            muxer.stop()
        } catch (e: RuntimeException) {
            abort()
            throw IOException("Cannot finish $output", e)
        }
        release()
        return durationUs
    }

    /** Stops and deletes the file. */
    fun abort() {
        if (!closed) release()
        output.delete()
    }

    private fun release() {
        closed = true
        encoder.close()
        runCatching { muxer.release() }
    }

    /** The encoder's frames, into the file's one track. */
    private inner class Muxed : AacEncoder.Frames {
        override fun format(format: MediaFormat) {
            check(!muxing) { "The encoder changed its format twice" }
            track = muxer.addTrack(format)
            muxer.start()
            muxing = true
        }

        override fun frame(data: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (muxing) muxer.writeSampleData(track, data, info)
        }
    }
}
