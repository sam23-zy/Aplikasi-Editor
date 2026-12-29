package com.frameflow.studio.core.media.export

import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.preview.RenderTarget
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ResolutionPreset.P1080
import com.frameflow.studio.core.model.ResolutionPreset.P1440
import com.frameflow.studio.core.model.ResolutionPreset.P2160
import com.frameflow.studio.core.model.ResolutionPreset.P480
import com.frameflow.studio.core.model.ResolutionPreset.P720
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.core.model.VideoCodec.H264
import com.frameflow.studio.core.model.VideoCodec.H265
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.max
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.addAudio
import org.junit.Test

class ExportRulesTest {

    /**
     * Encoders for [codecs] that make frames up to [maxShortSide] × [maxLongSide] (either way
     * round) at up to [maxFps] for a frame's short side, within [bitrates].
     */
    private class FakeCatalog(
        private val maxShortSide: Int = 2160,
        private val maxLongSide: Int = 3840,
        private val maxFps: (shortSide: Int) -> Int = { 60 },
        private val codecs: Set<VideoCodec> = setOf(H264, H265),
        private val bitrates: IntRange? = 1..Int.MAX_VALUE,
    ) : EncoderCatalog {
        override fun has(codec: VideoCodec) = codec in codecs

        override fun supports(codec: VideoCodec, width: Int, height: Int, frameRate: Int): Boolean {
            val short = min(width, height)
            return codec in codecs && short <= maxShortSide && max(width, height) <= maxLongSide && frameRate <= maxFps(short)
        }

        override fun bitrateRange(codec: VideoCodec): IntRange? = bitrates.takeIf { codec in codecs }

        override fun hasBothKinds(codec: VideoCodec) = false

        override fun softwareOnly(): EncoderCatalog = this
    }

    private val anyEncoder = FakeCatalog()

    @Test
    fun silentExportAsksFor32Kbps() {
        val settings = VideoExportSettings(P1080, 30, H264, ExportQuality.RECOMMENDED, audioKbps = 192)

        assertEquals(32_000, ExportRules.audioBitrate(settings, hasSound = false))
        assertEquals(32_000, ExportRules.SILENT_AUDIO_BPS)
    }

    @Test
    fun exportWithSoundAsksForItsSetting() {
        val settings = VideoExportSettings(P1080, 30, H264, ExportQuality.RECOMMENDED, audioKbps = 192)

        assertEquals(192_000, ExportRules.audioBitrate(settings, hasSound = true))
    }

    @Test
    fun bitrateTable() {
        assertEquals(10_000_000, ExportRules.videoBitrate(P1080, 30, H264, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(47_250_000, ExportRules.videoBitrate(P2160, 60, H265, ExportQuality.HIGHER, anyEncoder))
        assertEquals(1_500_000, ExportRules.videoBitrate(P480, 24, H264, ExportQuality.SMALLER, anyEncoder))
    }

    @Test
    fun bitrateTable_everySizeRateCodecAndQualityStep() {
        assertEquals(2_500_000, ExportRules.videoBitrate(P480, 30, H264, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(5_000_000, ExportRules.videoBitrate(P720, 30, H264, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(16_000_000, ExportRules.videoBitrate(P1440, 25, H264, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(35_000_000, ExportRules.videoBitrate(P2160, 24, H264, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(7_500_000, ExportRules.videoBitrate(P720, 50, H264, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(6_000_000, ExportRules.videoBitrate(P1080, 30, H265, ExportQuality.RECOMMENDED, anyEncoder))
        assertEquals(15_000_000, ExportRules.videoBitrate(P1080, 30, H264, ExportQuality.HIGHER, anyEncoder))
    }

    @Test
    fun bitrateClampsToTheEncoderRange() {
        val narrow = FakeCatalog(bitrates = 2_000_000..8_000_000)

        assertEquals(8_000_000, ExportRules.videoBitrate(P1080, 30, H264, ExportQuality.RECOMMENDED, narrow))
        assertEquals(2_000_000, ExportRules.videoBitrate(P480, 24, H264, ExportQuality.SMALLER, narrow))
        assertEquals(5_000_000, ExportRules.videoBitrate(P720, 30, H264, ExportQuality.RECOMMENDED, narrow))
    }

    @Test
    fun aCapKeepsTheVideoBitrateAtOrBelowIt() {
        val capped = VideoExportSettings(P1080, 30, H264, ExportQuality.HIGHER, 128, maxVideoBps = 7_000_000)

        assertEquals(7_000_000, ExportRules.videoBitrate(capped, anyEncoder), "15 Mbit/s wanted, 7 allowed")
        assertEquals(6_000_000, ExportRules.videoBitrate(capped.copy(quality = ExportQuality.SMALLER), anyEncoder), "below the cap, the table's")
        assertEquals(15_000_000, ExportRules.videoBitrate(capped.copy(maxVideoBps = null), anyEncoder))
        assertEquals(
            2_000_000,
            ExportRules.videoBitrate(capped.copy(maxVideoBps = 1_000_000), FakeCatalog(bitrates = 2_000_000..8_000_000)),
            "never below what the encoder takes",
        )
    }

    @Test
    fun bitrateIsTheTablesWhenTheEncoderGivesNoRange() {
        assertEquals(10_000_000, ExportRules.videoBitrate(P1080, 30, H264, ExportQuality.RECOMMENDED, FakeCatalog(bitrates = null)))
    }

    @Test
    fun resolutionsOnlyWhatTheEncoderMakes() {
        val upTo1080 = FakeCatalog(maxShortSide = 1080, maxLongSide = 1920)

        assertEquals(listOf(P480, P720, P1080), ExportRules.resolutions(AspectRatio.Portrait9x16, 30, H264, upTo1080))
        assertEquals(emptyList(), ExportRules.resolutions(AspectRatio.Portrait9x16, 30, H265, FakeCatalog(codecs = setOf(H264))))
    }

    @Test
    fun resolutionsFollowTheProjectsShape() {
        val longSide1920 = FakeCatalog(maxLongSide = 1920)

        // 1440p square is 1440×1440, inside a long side of 1920; 1440p at 9:16 is 1440×2560, outside it.
        assertEquals(listOf(P480, P720, P1080, P1440), ExportRules.resolutions(AspectRatio.Square, 30, H264, longSide1920))
        assertEquals(listOf(P480, P720, P1080), ExportRules.resolutions(AspectRatio.Portrait9x16, 30, H264, longSide1920))
    }

    @Test
    fun frameRatesFollowTheResolution() {
        val fastUpTo1080 = FakeCatalog(maxFps = { short -> if (short > 1080) 30 else 60 })

        assertEquals(listOf(24, 25, 30), ExportRules.frameRates(AspectRatio.Landscape16x9, P2160, H264, fastUpTo1080))
        assertEquals(listOf(24, 25, 30, 50, 60), ExportRules.frameRates(AspectRatio.Landscape16x9, P1080, H264, fastUpTo1080))
        assertEquals(listOf(P480, P720, P1080), ExportRules.resolutions(AspectRatio.Landscape16x9, 60, H264, fastUpTo1080))
        assertEquals(ExportRules.FRAME_RATES, listOf(24, 25, 30, 50, 60))
        assertEquals(ExportRules.AUDIO_KBPS, listOf(128, 192, 256, 320))
    }

    @Test
    fun maxShortSideCapsCompress() {
        assertEquals(listOf(P480, P720), ExportRules.resolutions(AspectRatio.Landscape16x9, 30, H264, anyEncoder, maxShortSide = 720))
        assertEquals(listOf(P480, P720, P1080), ExportRules.resolutions(AspectRatio.Landscape16x9, 30, H264, anyEncoder, maxShortSide = 1080))
        assertEquals(listOf(P480, P720), ExportRules.resolutions(AspectRatio.Landscape16x9, 30, H264, anyEncoder, maxShortSide = 1079))
        assertEquals(emptyList(), ExportRules.resolutions(AspectRatio.Landscape16x9, 30, H264, anyEncoder, maxShortSide = 360))
    }

    @Test
    fun exportTargetIsTheProjectsShapeAtTheChosenSizeAndRate() {
        val settings = VideoExportSettings(P1080, 60, H264, ExportQuality.RECOMMENDED, audioKbps = 192)

        assertEquals(RenderTarget.Export(1080, 1920, 60), ExportRules.target(AspectRatio.Portrait9x16, settings))
        assertEquals(RenderTarget.Export(640, 480, 24), ExportRules.target(AspectRatio(4, 3), settings.copy(resolution = P480, frameRate = 24)))
    }

    @Test
    fun estimate() {
        assertEquals(12_740_000L, ExportRules.estimateBytes(durationUs = 10_000_000, videoBps = 10_000_000, audioBps = 192_000))
        assertEquals(0L, ExportRules.estimateBytes(durationUs = 0, videoBps = 10_000_000, audioBps = 192_000))
        // An hour at 4K's highest bitrate does not overflow.
        assertEquals(21_262_500_000L, ExportRules.estimateBytes(3_600_000_000, 47_250_000, 0))
    }

    @Test
    fun fileNameIsSafe() {
        assertEquals("a_b_c 2026-12-22 14.05.09.mp4", ExportRules.fileName("a/b:c", at("2026-12-22T14:05:09Z"), ZoneOffset.UTC, "mp4"))
        assertEquals(
            "x_y_z_w_v_u_ 2026-12-22 14.05.09.jpg",
            ExportRules.fileName("x*y?z\"w<v>u|", at("2026-12-22T14:05:09Z"), ZoneOffset.UTC, "jpg"),
        )
    }

    @Test
    fun fileNameUsesTheLocalTime() {
        assertEquals(
            "Trip 2026-12-22 22.05.09.webp",
            ExportRules.fileName("Trip", at("2026-12-22T14:05:09Z"), ZoneId.of("Asia/Kuala_Lumpur"), "webp"),
        )
    }

    @Test
    fun fileNameOfANamelessProjectSaysFRAMEFLOW() {
        val noon = at("2026-12-22T12:00:00Z")

        assertEquals("FRAMEFLOW 2026-12-22 12.00.00.mp4", ExportRules.fileName("   ", noon, ZoneOffset.UTC, "mp4"))
        assertEquals("FRAMEFLOW 2026-12-22 12.00.00.mp4", ExportRules.fileName("...", noon, ZoneOffset.UTC, "mp4"))
        assertEquals("My Trip 2026-12-22 12.00.00.mp4", ExportRules.fileName("  My\tTrip\n", noon, ZoneOffset.UTC, "mp4"))
        assertEquals("hidden 2026-12-22 12.00.00.mp4", ExportRules.fileName(".hidden", noon, ZoneOffset.UTC, "mp4"))
    }

    @Test
    fun fileNameIsCutToFitTheFileSystem_neverInsideALetter() {
        val noon = at("2026-12-22T12:00:00Z")

        assertEquals("a".repeat(80) + " 2026-12-22 12.00.00.mp4", ExportRules.fileName("a".repeat(300), noon, ZoneOffset.UTC, "mp4"))
        // The 80th character is the first half of an emoji: the emoji is left out whole.
        assertEquals("a".repeat(79) + " 2026-12-22 12.00.00.mp4", ExportRules.fileName("a".repeat(79) + "😀b", noon, ZoneOffset.UTC, "mp4"))
    }

    @Test
    fun compressedNameKeepsTheVideosNameWithoutItsExtension() {
        assertEquals("Holiday compressed.mp4", ExportRules.compressedName("Holiday.MOV"))
        assertEquals("my.trip compressed.mp4", ExportRules.compressedName("my.trip.mp4"))
        assertEquals("Holiday compressed.mp4", ExportRules.compressedName("Holiday"))
        assertEquals("a_b_c compressed.mp4", ExportRules.compressedName("a/b:c.mp4"))
        assertEquals("FRAMEFLOW compressed.mp4", ExportRules.compressedName("  "))
        assertEquals("a".repeat(80) + " compressed.mp4", ExportRules.compressedName("a".repeat(300) + ".mp4"))
    }

    @Test
    fun soundComesFromAnythingThatIsHeard() {
        val loud = video("v1", hasAudio = true)
        val mute = video("v2", hasAudio = false)
        val photo = MediaAsset(id = "p1", uri = "content://p1", kind = MediaKind.IMAGE, displayName = "p1.jpg", width = 10, height = 10)
        val song = MediaAsset(id = "s1", uri = "content://s1", kind = MediaKind.AUDIO, displayName = "s1.m4a", durationUs = 1_000_000, hasAudio = true)
        fun heard(document: ProjectDocument, offline: Set<String> = emptySet()) = ExportRules.hasSound(RenderPlanner.plan(document, offline))

        assertTrue(heard(document(loud to 1f)))
        assertFalse(heard(document(loud to 0f)))
        assertFalse(heard(document(mute to 1f, photo to 1f)))
        assertTrue(heard(document(photo to 1f, loud to 0.2f)))
        assertFalse(heard(document(loud to 1f), offline = setOf("v1")))
        assertTrue(heard(document(photo to 1f).addAudio(song, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)), "music under a photo")
    }

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun video(id: String, hasAudio: Boolean) = MediaAsset(
        id = id,
        uri = "content://$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        durationUs = 1_000_000,
        width = 1920,
        height = 1080,
        hasAudio = hasAudio,
    )

    private fun document(vararg clips: Pair<MediaAsset, Float>) = ProjectDocument(
        id = "p",
        name = "P",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Landscape16x9, ResolutionPreset.P1080, frameRate = 30),
        assets = clips.map { it.first }.distinct(),
        timeline = Timeline(
            listOf(
                Track(
                    id = "main",
                    kind = TrackKind.MAIN,
                    clips = clips.mapIndexed { index, (asset, volume) ->
                        Clip(id = "c$index", assetId = asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000, volume = volume)
                    },
                ).packed(),
            ),
        ),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )
}
