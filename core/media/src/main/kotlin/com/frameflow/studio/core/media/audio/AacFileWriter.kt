package com.frameflow.studio.core.media.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.nio.ByteOrder

/**
 * Encodes 16-bit PCM to AAC-LC in an MPEG-4 file, block by block, with the phone's encoder. Not
 * thread-safe: use it from one thread.
 *
 * @throws IOException when [output] cannot be written, leaving nothing there.
 */
class AacFileWriter(
    private val output: File,
    private val sampleRate: Int = 48_000,
    private val channels: Int = 1,
    bitrate: Int = 128_000,
) {
    private val muxer: MediaMuxer = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxing = false
    private var framesQueued = 0L
    private var closed = false

    init {
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_BYTES)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
            } catch (e: RuntimeException) {
                codec.release()
                throw e
            }
        } catch (e: Exception) {
            muxer.release()
            output.delete()
            throw IOException("No AAC encoder for $sampleRate Hz", e)
        }
    }

    /** How much sound has been written. */
    val durationUs: Long get() = framesQueued * 1_000_000 / sampleRate

    /** Encodes the first [count] samples of [pcm], interleaved by channel. */
    fun write(pcm: ShortArray, count: Int) {
        check(!closed) { "The file is closed" }
        var offset = 0
        while (offset < count) {
            val index = codec.dequeueInputBuffer(TIMEOUT_US)
            if (index < 0) {
                drain(endOfStream = false)
                continue
            }
            val buffer = checkNotNull(codec.getInputBuffer(index)).order(ByteOrder.nativeOrder())
            buffer.clear()
            val samples = minOf(count - offset, buffer.remaining() / 2 / channels * channels)
            buffer.asShortBuffer().put(pcm, offset, samples)
            codec.queueInputBuffer(index, 0, samples * 2, durationUs, 0)
            framesQueued += samples / channels
            offset += samples
            drain(endOfStream = false)
        }
    }

    /** Finishes the file; how long it is. With nothing written there is no file, and it is 0. */
    fun finish(): Long {
        check(!closed) { "The file is closed" }
        if (framesQueued == 0L) {
            abort()
            return 0
        }
        try {
            val deadline = SystemClock.elapsedRealtime() + END_TIMEOUT_MS
            var queued = false
            while (!queued) {
                check(SystemClock.elapsedRealtime() < deadline) { "The encoder took no end of stream" }
                val index = codec.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    codec.queueInputBuffer(index, 0, 0, durationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    queued = true
                } else {
                    drain(endOfStream = false)
                }
            }
            drain(endOfStream = true)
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
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { muxer.release() }
    }

    private fun drain(endOfStream: Boolean) {
        val deadline = SystemClock.elapsedRealtime() + END_TIMEOUT_MS
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    check(SystemClock.elapsedRealtime() < deadline) { "The encoder did not finish" }
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(!muxing) { "The encoder changed its format twice" }
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxing = true
                }
                index >= 0 -> {
                    val buffer = checkNotNull(codec.getOutputBuffer(index))
                    // The codec's setup data travels in the track's format.
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0 && muxing) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buffer, info)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val END_TIMEOUT_MS = 5_000L
        const val MAX_INPUT_BYTES = 16_384
    }
}
