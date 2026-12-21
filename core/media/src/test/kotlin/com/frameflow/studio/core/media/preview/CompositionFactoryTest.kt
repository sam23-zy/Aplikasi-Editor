package com.frameflow.studio.core.media.preview

import androidx.media3.common.util.Size
import androidx.media3.effect.Presentation
import androidx.media3.transformer.EditedMediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompositionFactoryTest {

    private val factory = CompositionFactory()
    private val video1 = video("v1", durationUs = 10_000_000)
    private val video2 = video("v2", durationUs = 8_000_000)
    private val photo = MediaAsset(
        id = "p1",
        uri = "content://media/external/images/media/3",
        kind = MediaKind.IMAGE,
        displayName = "p1.jpg",
        width = 4000,
        height = 3000,
    )

    @Test
    fun documentWithoutClipsGivesNoComposition() {
        assertNull(factory.build(document(assets = listOf(video1), clips = emptyList()), offlineAssetIds = emptySet()))
    }

    @Test
    fun offlineAssetsAreLeftOutOfThePreview() {
        val doc = document(
            assets = listOf(video1, video2),
            clips = listOf(clip("c1", video1, 0, 10_000_000), clip("c2", video2, 0, 8_000_000)),
        )

        val composition = factory.build(doc, offlineAssetIds = setOf("v1"))!!

        assertEquals(listOf(video2.uri), items(composition).map { it.mediaItem.localConfiguration!!.uri.toString() })
    }

    @Test
    fun documentWhoseClipsAreAllOfflineGivesNoComposition() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        assertNull(factory.build(doc, offlineAssetIds = setOf("v1")))
    }

    @Test
    fun photoClipIsShownForItsClipDurationAtTheCanvasFrameRate() {
        val doc = document(assets = listOf(photo), clips = listOf(clip("c1", photo, 0, 3_000_000)))

        val item = items(factory.build(doc, emptySet())!!).single()

        assertEquals(3_000_000L, item.durationUs)
        assertEquals(3_000L, item.mediaItem.localConfiguration!!.imageDurationMs)
        assertEquals(30, item.frameRate)
    }

    @Test
    fun videoClipIsTrimmedToItsSourceRange() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 1_000_000, 4_000_000)))

        val item = items(factory.build(doc, emptySet())!!).single()

        assertEquals(1_000_000L, item.mediaItem.clippingConfiguration.startPositionUs)
        assertEquals(4_000_000L, item.mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(10_000_000L, item.durationUs)
    }

    @Test
    fun everyClipIsFittedIntoTheCanvasAtPreviewSize() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        val effects = items(factory.build(doc, emptySet())!!).single().effects.videoEffects
        val presentation = effects.filterIsInstance<Presentation>().single()

        // A 9:16 1080p canvas previews at 720×1280, whatever the clip's own size.
        assertEquals(Size(720, 1280), presentation.configure(1920, 1080))
    }

    private fun items(composition: androidx.media3.transformer.Composition): List<EditedMediaItem> =
        composition.sequences.single().editedMediaItems

    private fun video(id: String, durationUs: Long) = MediaAsset(
        id = id,
        uri = "content://media/external/video/media/$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        durationUs = durationUs,
        width = 1920,
        height = 1080,
        hasAudio = true,
    )

    private fun clip(id: String, asset: MediaAsset, fromUs: Long, toUs: Long) =
        Clip(id = id, assetId = asset.id, startUs = 0, sourceStartUs = fromUs, sourceEndUs = toUs)

    private fun document(assets: List<MediaAsset>, clips: List<Clip>) = ProjectDocument(
        id = "p",
        name = "P",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        assets = assets,
        timeline = Timeline(listOf(Track(id = "main", kind = TrackKind.MAIN, clips = clips).packed())),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )
}
