package com.frameflow.studio.core.media.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Decodes the first sound track of a file, a video's included, into 16-bit PCM a block at a time,
 * with the phone's own decoders. Blocking: call it off the main thread.
 */
class PcmDecoder(private val context: Context) {

    /** What came of a [decode]. */
    enum class Result {
        /** Every block was handed over. */
        DECODED,

        /** The file opened, but it has no sound this phone can decode. */
        NO_SOUND,

        /** The file could not be opened: missing, unreadable, or not media at all. */
        CANNOT_OPEN,
    }

    /** Receives interleaved samples: the first [count] of [samples], [channels] to a frame at [sampleRate]. */
    fun interface Sink {
        fun accept(samples: ShortArray, count: Int, sampleRate: Int, channels: Int)
    }

    /**
     * Decodes [uri]'s sound into [sink]. With a range, only the samples from [fromUs] until [toUs]
     * reach it, and decoding stops at [toUs].
     */
    suspend fun decode(uri: Uri, fromUs: Long = 0, toUs: Long = Long.MAX_VALUE, sink: Sink): Result {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (e: Exception) {
                return Result.CANNOT_OPEN
            }
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: return Result.NO_SOUND
            extractor.selectTrack(track)
            if (fromUs > 0) extractor.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            return pump(extractor, decoder, Output(format), Range(fromUs, toUs), sink)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No decoder for the format, or one that failed part of the way.
            return Result.NO_SOUND
        } finally {
            codec?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            extractor.release()
        }
    }

    private suspend fun pump(extractor: MediaExtractor, decoder: MediaCodec, output: Output, range: Range, sink: Sink): Result {
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var produced = false
        var idle = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            var progressed = false
            if (!inputDone) {
                val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                    progressed = true
                }
            }
            val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                output.read(decoder.outputFormat)
                progressed = true
            } else if (index >= 0) {
                if (range.limited && info.size > 0 && info.presentationTimeUs >= range.toUs) {
                    // Everything from here on is past the range.
                    decoder.releaseOutputBuffer(index, false)
                    return if (produced) Result.DECODED else Result.NO_SOUND
                }
                if (info.size > 0) {
                    val buffer = decoder.getOutputBuffer(index)!!
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val count = output.convert(buffer) ?: return Result.NO_SOUND
                    val kept = range.keep(output, count, info.presentationTimeUs)
                    if (kept > 0) {
                        sink.accept(output.samples, kept, output.sampleRate, output.channels)
                        produced = true
                    }
                }
                decoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    return if (produced) Result.DECODED else Result.NO_SOUND
                }
                progressed = true
            }
            idle = if (progressed) 0 else idle + 1
            // A decoder that takes nothing and gives nothing for seconds is stuck.
            if (idle > MAX_IDLE_ROUNDS) return Result.NO_SOUND
        }
    }

    /** The time range asked for; without one, every sample is kept as the decoder gives it. */
    private class Range(val fromUs: Long, val toUs: Long) {
        val limited = fromUs > 0 || toUs != Long.MAX_VALUE

        /** Moves the samples of [output]'s first [count] that fall in the range to its start; their count. */
        fun keep(output: Output, count: Int, startUs: Long): Int {
            if (!limited || count <= 0) return count
            val channels = output.channels
            val kept = PcmRange.kept(startUs, count / channels, output.sampleRate, fromUs, toUs)
            if (kept.isEmpty()) return 0
            val first = kept.first * channels
            val samples = (kept.last + 1 - kept.first) * channels
            if (first > 0) System.arraycopy(output.samples, first, output.samples, 0, samples)
            return samples
        }
    }

    /** The decoder's output format, and a reusable block of samples in 16 bits. */
    private class Output(format: MediaFormat) {
        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        private var encoding = AudioFormat.ENCODING_PCM_16BIT
        var samples = ShortArray(0)
            private set

        fun read(format: MediaFormat) {
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
        }

        /** Converts [buffer] into [samples]; their count, or null for an encoding it cannot read. */
        fun convert(buffer: ByteBuffer): Int? {
            val bytes = buffer.slice().order(ByteOrder.nativeOrder())
            return when (encoding) {
                AudioFormat.ENCODING_PCM_16BIT -> {
                    val shorts = bytes.asShortBuffer()
                    val count = shorts.remaining()
                    room(count)
                    shorts.get(samples, 0, count)
                    count
                }
                AudioFormat.ENCODING_PCM_FLOAT -> {
                    val floats = bytes.asFloatBuffer()
                    val count = floats.remaining()
                    room(count)
                    for (i in 0 until count) samples[i] = (floats.get(i).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    count
                }
                AudioFormat.ENCODING_PCM_8BIT -> {
                    val count = bytes.remaining()
                    room(count)
                    for (i in 0 until count) samples[i] = (((bytes.get(i).toInt() and 0xFF) - 128) shl 8).toShort()
                    count
                }
                else -> null
            }
        }

        private fun room(count: Int) {
            if (samples.size < count) samples = ShortArray(count)
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val MAX_IDLE_ROUNDS = 500
    }
}
