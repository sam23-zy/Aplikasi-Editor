package com.frameflow.studio.core.media.capabilities

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

@RunWith(AndroidJUnit4::class)
class AndroidVideoEncoderCapabilitiesTest {
    @After
    fun reset() = ShadowMediaCodecList.reset()

    /** A landscape-only encoder up to [maxWidth]×[maxHeight] at [maxFps]. */
    private fun landscapeEncoder(maxWidth: Int, maxHeight: Int, maxFps: Double) = EncoderCheck { width, height, fps ->
        width >= height && width <= maxWidth && height <= maxHeight && fps <= maxFps
    }

    @Test
    fun aSizeAndRateWithinAnEncodersLimitsIsSupported() {
        val capabilities = AndroidVideoEncoderCapabilities { listOf(landscapeEncoder(1920, 1080, 60.0)) }

        assertTrue(capabilities.supports(1920, 1080, 60))
        assertFalse(capabilities.supports(3840, 2160, 30))
        assertFalse(capabilities.supports(1920, 1080, 120))
    }

    @Test
    fun portraitIsAskedTheOtherWayRoundWhenAnEncoderOnlyTakesLandscape() {
        val capabilities = AndroidVideoEncoderCapabilities { listOf(landscapeEncoder(1920, 1080, 30.0)) }

        assertTrue(capabilities.supports(1080, 1920, 30))
    }

    @Test
    fun anyEncoderThatFitsIsEnough() {
        val capabilities = AndroidVideoEncoderCapabilities {
            listOf(landscapeEncoder(1280, 720, 30.0), landscapeEncoder(3840, 2160, 30.0))
        }

        assertTrue(capabilities.supports(3840, 2160, 30))
    }

    @Test
    fun theEncoderListIsReadOnce() {
        var reads = 0
        val capabilities = AndroidVideoEncoderCapabilities {
            reads++
            listOf(landscapeEncoder(1920, 1080, 30.0))
        }

        capabilities.supports(1280, 720, 30)
        capabilities.supports(1920, 1080, 30)

        assertEquals(1, reads)
    }

    @Test
    fun aDeviceWhoseCodecsCannotBeListedSupportsNothing() {
        val capabilities = AndroidVideoEncoderCapabilities { throw IllegalStateException("media service died") }

        assertFalse(capabilities.supports(1280, 720, 30))
    }

    private fun addCodec(name: String, mime: String, encoder: Boolean) {
        val format = MediaFormat().apply {
            setString(MediaFormat.KEY_MIME, mime)
            setInteger("max-width", 1920)
            setInteger("max-height", 1920)
        }
        val capabilities = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(format)
            .setIsEncoder(encoder)
            .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatSurface))
            .setProfileLevels(
                arrayOf(
                    CodecProfileLevel().apply {
                        profile = CodecProfileLevel.AVCProfileHigh
                        level = CodecProfileLevel.AVCLevel51
                    },
                ),
            )
            .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder().setName(name).setIsEncoder(encoder).setCapabilities(capabilities).build(),
        )
    }

    @Test
    fun onlyTheDevicesH264EncodersAreAsked() {
        addCodec("c2.test.avc.decoder", MediaFormat.MIMETYPE_VIDEO_AVC, encoder = false)
        addCodec("c2.test.hevc.encoder", MediaFormat.MIMETYPE_VIDEO_HEVC, encoder = true)
        addCodec("c2.test.avc.encoder", MediaFormat.MIMETYPE_VIDEO_AVC, encoder = true)

        assertEquals(1, h264Encoders().size)
    }

    @Test
    fun aDeviceWithoutAnH264EncoderSupportsNothing() {
        addCodec("c2.test.hevc.encoder", MediaFormat.MIMETYPE_VIDEO_HEVC, encoder = true)

        assertFalse(AndroidVideoEncoderCapabilities().supports(1280, 720, 30))
    }
}
