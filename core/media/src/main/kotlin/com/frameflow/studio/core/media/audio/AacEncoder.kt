package com.frameflow.studio.core.media.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The phone's AAC-LC encoder: 16-bit PCM goes in, and each encoded frame is handed to [frames] as
 * it comes out, without the codec's set-up data. Not thread-safe: use it from one thread.
 *
 * @throws IOException when the phone has no AAC encoder for [sampleRate] and [channels].
 */
internal class AacEncoder(
    private val sampleRate: Int,
    private val channels: Int,
    bitrate: Int,
    private val frames: Frames,
) : Closeable {
    /** Where the encoded sound goes. */
    interface Frames {
        /** The codec's output format: once, before the first frame. */
        fun format(format: MediaFormat)

        /** One encoded frame, the bytes of [data] from its position to its limit, described by [info]. */
        fun frame(data: ByteBuffer, info: MediaCodec.BufferInfo)
    }

    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var released = false

    /** Frames of sound (one sample of each channel) handed to the encoder. */
    var framesQueued = 0L
        private set

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_BYTES)
        }
        val created = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        } catch (e: Exception) {
            throw IOException("No AAC encoder for $sampleRate Hz", e)
        }
        try {
            created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            created.start()
        } catch (e: Exception) {
            created.release()
            throw IOException("No AAC encoder for $sampleRate Hz", e)
        }
        codec = created
    }

    /** How much sound has been handed to the encoder. */
    val durationUs: Long get() = framesQueued * 1_000_000 / sampleRate

    /** Encodes the first [count] samples of [pcm], interleaved by channel. */
    fun write(pcm: ShortArray, count: Int) {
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

    /** Ends the stream and hands over the frames still in the encoder. */
    fun finish() {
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
    }

    /** Lets the encoder go; nothing more is handed over. */
    override fun close() {
        if (released) return
        released = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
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
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> frames.format(codec.outputFormat)
                index >= 0 -> {
                    val buffer = checkNotNull(codec.getOutputBuffer(index))
                    // The codec's set-up data travels in its format, or in each ADTS header.
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        frames.frame(buffer, info)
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
