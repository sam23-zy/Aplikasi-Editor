package com.frameflow.studio.core.media.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Plays a piece of sound at its [curve]: its volume and fades, in the piece's own time. Media3
 * changes the speed before this runs, so the frames it sees are in timeline time; where they start
 * comes with each flush. 16-bit results are held at the limits of the format instead of wrapping
 * round, which Media3's own gain stage does above full volume.
 */
@OptIn(UnstableApi::class)
class ClipGainProcessor(val curve: GainCurve) : BaseAudioProcessor() {
    /** The frame the next input starts at, counted from the start of the piece. */
    private var frame = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    /** Nothing to do when the gain is 1 from the start for good. */
    override fun isActive(): Boolean = super.isActive() && curve.isUnity(0) != Long.MAX_VALUE

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val format = inputAudioFormat
        val output = replaceOutputBuffer(inputBuffer.remaining())
        while (inputBuffer.hasRemaining()) {
            val timeUs = frame * MICROS / format.sampleRate
            val unityUntilUs = curve.isUnity(timeUs)
            if (unityUntilUs != null) {
                copyFrames(inputBuffer, output, format, framesBefore(unityUntilUs, format.sampleRate))
                continue
            }
            val gain = curve.gainAt(timeUs)
            repeat(format.channelCount) {
                if (format.encoding == C.ENCODING_PCM_16BIT) {
                    val scaled = (inputBuffer.getShort() * gain).roundToInt()
                    output.putShort(scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                } else {
                    output.putFloat(inputBuffer.getFloat() * gain)
                }
            }
            frame++
        }
        output.flip()
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        val sampleRate = inputAudioFormat.sampleRate
        frame = if (sampleRate > 0) Util.durationUsToSampleCount(streamMetadata.positionOffsetUs, sampleRate) else 0
    }

    override fun onReset() {
        frame = 0
    }

    /** Copies up to the frame before [untilFrame] (at least one frame) unchanged. */
    private fun copyFrames(input: ByteBuffer, output: ByteBuffer, format: AudioFormat, untilFrame: Long) {
        val available = input.remaining() / format.bytesPerFrame
        val count = (untilFrame - frame).coerceIn(1, available.toLong()).toInt()
        val limit = input.limit()
        input.limit(input.position() + count * format.bytesPerFrame)
        output.put(input)
        input.limit(limit)
        frame += count
    }

    /** The first frame at or after [timeUs]; frames before it are earlier than [timeUs]. */
    private fun framesBefore(timeUs: Long, sampleRate: Int): Long =
        if (timeUs == Long.MAX_VALUE) Long.MAX_VALUE else (timeUs * sampleRate + MICROS - 1) / MICROS

    private companion object {
        const val MICROS = 1_000_000L
    }
}
