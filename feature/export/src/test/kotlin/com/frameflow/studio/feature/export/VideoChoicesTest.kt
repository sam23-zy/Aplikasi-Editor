package com.frameflow.studio.feature.export

import com.frameflow.studio.core.media.capabilities.forHardware
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.VideoCodec
import kotlin.test.assertEquals
import org.junit.Test

class VideoChoicesTest {

    @Test
    fun lengthCountsOfflineClipsAsGaps() {
        val document = document(video("v1", 10_000_000), video("v2", 5_000_000))

        assertEquals(15_000_000L, VideoChoices.lengthUs(document, offlineAssetIds = emptySet()))
        assertEquals(15_000_000L, VideoChoices.lengthUs(document, offlineAssetIds = setOf("v1")), "an offline first clip keeps its place")
        assertEquals(0L, VideoChoices.lengthUs(document, offlineAssetIds = setOf("v1", "v2")), "nothing to show")
    }

    @Test
    fun savedDefaultsOutsideTheSoftwareRangeFallBack() {
        // The hardware makes 2160p60 in both codecs; the software encoder only H.264 up to 1080p30.
        val catalog = FakeCatalog(
            limits = mapOf(VideoCodec.H264 to { _ -> 2160 }, VideoCodec.H265 to { _ -> 2160 }),
            software = FakeCatalog(mapOf(VideoCodec.H264 to { fps -> if (fps <= 30) 1080 else 0 })),
        )
        val defaults = AppSettings(defaultResolution = ResolutionPreset.P1080, defaultFrameRate = 60, exportCodec = VideoCodec.H265)
        val canvas = Canvas(AspectRatio(9, 16), ResolutionPreset.P1080, 60)

        val start = VideoChoices.initial(canvas, defaults, catalog.forHardware(enabled = false))

        assertEquals(VideoCodec.H264, start?.codec)
        assertEquals(ResolutionPreset.P1080, start?.resolution)
        assertEquals(30, start?.frameRate)
    }

    private fun video(id: String, durationUs: Long) = MediaAsset(
        id = id,
        uri = "content://media/$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        durationUs = durationUs,
        width = 1920,
        height = 1080,
        hasAudio = true,
    )

    private fun document(vararg assets: MediaAsset) = ProjectDocument(
        id = "p",
        name = "P",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        assets = assets.toList(),
        timeline = Timeline(
            listOf(
                Track(
                    id = "main",
                    kind = TrackKind.MAIN,
                    clips = assets.mapIndexed { i, asset -> Clip("c$i", asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = asset.durationUs) },
                ).packed(),
            ),
        ),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )
}
