package com.frameflow.studio.core.media.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import com.frameflow.studio.core.media.render.GainRamp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipGainProcessorTest {

    @Test
    fun doubleVolumeClampsInsteadOfWrapping() {
        val processor = configured(GainCurve(2f, emptyList()), C.ENCODING_PCM_16BIT, channels = 1)

        processor.queueInput(shorts(30_000, -30_000, 1_000))

        assertEquals(listOf<Short>(32_767, -32_768, 2_000), processor.output.shorts())
    }

    @Test
    fun positionComesFromTheFlush() {
        val processor = configured(GainCurve(1f, listOf(GainRamp(0, 1_000_000, rising = true))), C.ENCODING_PCM_16BIT, channels = 1)
        processor.flush(StreamMetadata.Builder().setPositionOffsetUs(500_000).build())

        processor.queueInput(shorts(10_000))

        // Half way through the fade-in: sin(π/4) of the level.
        assertEquals(7_071f, processor.output.shorts().single().toFloat(), 2f)
    }

    @Test
    fun floatInputIsScaled() {
        val processor = configured(GainCurve(2f, emptyList()), C.ENCODING_PCM_FLOAT, channels = 2)

        processor.queueInput(floats(0.25f, -0.1f))

        val (left, right) = processor.output.floats()
        assertEquals(0.5f, left, 1e-6f)
        assertEquals(-0.2f, right, 1e-6f)
    }

    @Test
    fun unityForeverIsInactive_andAnyOtherCurveIsActive() {
        assertFalse(configured(GainCurve(1f, emptyList()), C.ENCODING_PCM_16BIT, channels = 2).isActive)
        assertTrue(configured(GainCurve(0f, emptyList()), C.ENCODING_PCM_16BIT, channels = 2).isActive)
        assertTrue(configured(GainCurve(1f, listOf(GainRamp(5_000_000, 1_000_000, rising = false))), C.ENCODING_PCM_16BIT, channels = 2).isActive)
    }

    @Test
    fun aFadeOutAcrossBuffersFollowsTheFrames() {
        // 1 kHz frames: the fade-out runs over frames 2..5.
        val processor = configured(GainCurve(1f, listOf(GainRamp(2_000, 4_000, rising = false))), C.ENCODING_PCM_16BIT, channels = 1, sampleRate = 1_000)

        processor.queueInput(shorts(1_000, 1_000, 1_000))
        val first = processor.output.shorts()
        processor.queueInput(shorts(1_000, 1_000, 1_000, 1_000, 1_000))
        val second = processor.output.shorts()

        assertEquals(listOf<Short>(1_000, 1_000, 1_000), first)
        assertEquals(listOf<Short>(924, 707, 383, 0, 0), second)
    }

    private fun configured(curve: GainCurve, encoding: Int, channels: Int, sampleRate: Int = 48_000) =
        ClipGainProcessor(curve).apply {
            configure(AudioFormat(sampleRate, channels, encoding))
            flush(StreamMetadata.DEFAULT)
        }

    private fun shorts(vararg values: Int): ByteBuffer =
        ByteBuffer.allocateDirect(values.size * 2).order(ByteOrder.nativeOrder()).apply {
            values.forEach { putShort(it.toShort()) }
            flip()
        }

    private fun floats(vararg values: Float): ByteBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).apply {
            values.forEach { putFloat(it) }
            flip()
        }

    private fun ByteBuffer.shorts(): List<Short> = buildList { while (hasRemaining()) add(short) }

    private fun ByteBuffer.floats(): List<Float> = buildList { while (hasRemaining()) add(float) }
}
