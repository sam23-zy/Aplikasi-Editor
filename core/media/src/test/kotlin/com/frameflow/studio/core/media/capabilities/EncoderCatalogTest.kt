package com.frameflow.studio.core.media.capabilities

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.VideoCodec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

@RunWith(AndroidJUnit4::class)
class EncoderCatalogTest {
    @After
    fun reset() = ShadowMediaCodecList.reset()

    /** A landscape-only [codec] encoder up to [maxWidth]×[maxHeight] at [maxFps]. */
    private fun landscapeEncoder(
        maxWidth: Int,
        maxHeight: Int,
        maxFps: Double,
        codec: VideoCodec = VideoCodec.H264,
        bitrates: IntRange = 64_000..40_000_000,
    ) = VideoEncoder(codec, bitrates) { width, height, fps ->
        width >= height && width <= maxWidth && height <= maxHeight && fps <= maxFps
    }

    @Test
    fun aSizeAndRateWithinAnEncodersLimitsIsSupported() {
        val catalog = AndroidEncoderCatalog { listOf(landscapeEncoder(1920, 1080, 60.0)) }

        assertTrue(catalog.supports(VideoCodec.H264, 1920, 1080, 60))
        assertFalse(catalog.supports(VideoCodec.H264, 3840, 2160, 30))
        assertFalse(catalog.supports(VideoCodec.H264, 1920, 1080, 120))
    }

    @Test
    fun eitherOrientationCounts() {
        val catalog = AndroidEncoderCatalog { listOf(landscapeEncoder(1920, 1080, 30.0)) }

        assertTrue(catalog.supports(VideoCodec.H264, 1080, 1920, 30))
    }

    @Test
    fun anyEncoderThatFitsIsEnough() {
        val catalog = AndroidEncoderCatalog { listOf(landscapeEncoder(1280, 720, 30.0), landscapeEncoder(3840, 2160, 30.0)) }

        assertTrue(catalog.supports(VideoCodec.H264, 3840, 2160, 30))
    }

    @Test
    fun hevcAbsentMeansNoH265() {
        val catalog = AndroidEncoderCatalog { listOf(landscapeEncoder(3840, 2160, 60.0)) }

        assertTrue(catalog.has(VideoCodec.H264))
        assertFalse(catalog.has(VideoCodec.H265))
        assertFalse(catalog.supports(VideoCodec.H265, 1280, 720, 30))
        assertNull(catalog.bitrateRange(VideoCodec.H265))
    }

    @Test
    fun eachCodecIsAnsweredByItsOwnEncoders() {
        val catalog = AndroidEncoderCatalog {
            listOf(landscapeEncoder(3840, 2160, 60.0), landscapeEncoder(1920, 1080, 30.0, codec = VideoCodec.H265))
        }

        assertTrue(catalog.has(VideoCodec.H265))
        assertTrue(catalog.supports(VideoCodec.H265, 1920, 1080, 30))
        assertFalse(catalog.supports(VideoCodec.H265, 3840, 2160, 30))
        assertTrue(catalog.supports(VideoCodec.H264, 3840, 2160, 30))
    }

    @Test
    fun theBitrateRangeSpansAllOfACodecsEncoders() {
        val catalog = AndroidEncoderCatalog {
            listOf(
                landscapeEncoder(1920, 1080, 30.0, bitrates = 100_000..12_000_000),
                landscapeEncoder(3840, 2160, 30.0, bitrates = 500_000..80_000_000),
                landscapeEncoder(1920, 1080, 30.0, codec = VideoCodec.H265, bitrates = 1..2),
            )
        }

        assertEquals(100_000..80_000_000, catalog.bitrateRange(VideoCodec.H264))
    }

    @Test
    fun theEncoderListIsReadOnce() {
        var reads = 0
        val catalog = AndroidEncoderCatalog {
            reads++
            listOf(landscapeEncoder(1920, 1080, 30.0))
        }

        catalog.supports(VideoCodec.H264, 1280, 720, 30)
        catalog.has(VideoCodec.H265)
        catalog.bitrateRange(VideoCodec.H264)

        assertEquals(1, reads)
    }

    @Test
    fun aDeviceWhoseCodecsCannotBeListedHasNothing() {
        val catalog = AndroidEncoderCatalog { throw IllegalStateException("media service died") }

        assertFalse(catalog.has(VideoCodec.H264))
        assertFalse(catalog.supports(VideoCodec.H264, 1280, 720, 30))
        assertNull(catalog.bitrateRange(VideoCodec.H264))
    }

    @Test
    fun settingsAskAboutH264Only() {
        val catalog = AndroidEncoderCatalog { listOf(landscapeEncoder(3840, 2160, 60.0, codec = VideoCodec.H265)) }

        assertFalse(AndroidVideoEncoderCapabilities(catalog).supports(1280, 720, 30))
        assertTrue(AndroidVideoEncoderCapabilities(AndroidEncoderCatalog { listOf(landscapeEncoder(1280, 720, 30.0)) }).supports(720, 1280, 30))
    }

    private fun addCodec(name: String, mime: String, encoder: Boolean, bitrates: String = "1-20000000") {
        val format = MediaFormat().apply {
            setString(MediaFormat.KEY_MIME, mime)
            setInteger("max-width", 1920)
            setInteger("max-height", 1920)
            setString("bitrate-range", bitrates)
        }
        val profile = if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC) {
            CodecProfileLevel().apply {
                profile = CodecProfileLevel.HEVCProfileMain
                level = CodecProfileLevel.HEVCMainTierLevel51
            }
        } else {
            CodecProfileLevel().apply {
                profile = CodecProfileLevel.AVCProfileHigh
                level = CodecProfileLevel.AVCLevel51
            }
        }
        val capabilities = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(format)
            .setIsEncoder(encoder)
            .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatSurface))
            .setProfileLevels(arrayOf(profile))
            .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder().setName(name).setIsEncoder(encoder).setCapabilities(capabilities).build(),
        )
    }

    @Test
    fun theDevicesVideoEncodersAreReadByCodec() {
        addCodec("c2.test.avc.decoder", MediaFormat.MIMETYPE_VIDEO_AVC, encoder = false)
        addCodec("c2.test.hevc.encoder", MediaFormat.MIMETYPE_VIDEO_HEVC, encoder = true)
        addCodec("c2.test.avc.encoder", MediaFormat.MIMETYPE_VIDEO_AVC, encoder = true, bitrates = "64000-12000000")

        val encoders = deviceVideoEncoders()

        assertEquals(listOf(VideoCodec.H265, VideoCodec.H264), encoders.map { it.codec })
        val catalog = AndroidEncoderCatalog()
        assertTrue(catalog.has(VideoCodec.H264))
        assertTrue(catalog.has(VideoCodec.H265))
        assertEquals(64_000, catalog.bitrateRange(VideoCodec.H264)?.first)
    }

    @Test
    fun aDeviceWithoutAnH264EncoderCannotMakeH264() {
        addCodec("c2.test.hevc.encoder", MediaFormat.MIMETYPE_VIDEO_HEVC, encoder = true)

        assertFalse(AndroidEncoderCatalog().has(VideoCodec.H264))
        assertFalse(AndroidVideoEncoderCapabilities(AndroidEncoderCatalog()).supports(1280, 720, 30))
    }
}
