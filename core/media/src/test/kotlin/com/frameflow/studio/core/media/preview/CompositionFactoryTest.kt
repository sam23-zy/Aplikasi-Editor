package com.frameflow.studio.core.media.preview

import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.Size
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.EditedMediaItem
import org.junit.Assert.assertSame
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.color.BuiltInLooks
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompositionFactoryTest {

    private val factory = CompositionFactory(BuiltInLutSource())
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

    @Test
    fun build_appliesSpeedWithPitchKept() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000).copy(speed = 2f)))

        val item = items(factory.build(doc, emptySet())!!).single()

        assertEquals(2f, item.speedParameters.speedProvider.getSpeed(0))
        assertTrue(item.speedParameters.shouldMaintainPitch)
        assertEquals(5_000_000L, item.presentationDurationUs)
    }

    @Test
    fun build_leavesNormalSpeedAlone() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        val item = items(factory.build(doc, emptySet())!!).single()

        assertEquals(1f, item.speedParameters.speedProvider.getSpeed(0))
        assertEquals(10_000_000L, item.presentationDurationUs)
    }

    @Test
    fun build_addsGainOnlyWhenVolumeIsNotOne() {
        val doc = document(
            assets = listOf(video1, video2),
            clips = listOf(clip("c1", video1, 0, 10_000_000).copy(volume = 0.5f), clip("c2", video2, 0, 8_000_000)),
        )

        val (quiet, normal) = items(factory.build(doc, emptySet())!!)

        assertTrue(quiet.effects.audioProcessors.single() is GainProcessor)
        assertEquals(0, normal.effects.audioProcessors.size)
    }

    @Test
    fun build_fitsIntoTheCanvasAfterTheClipEffects() {
        val turned = clip("c1", video1, 0, 10_000_000).copy(transform = ClipTransform(rotationDegrees = 90))
        val mirrored = clip("c2", photo, 0, 3_000_000).copy(transform = ClipTransform(flipHorizontal = true))
        val doc = document(assets = listOf(video1, photo), clips = listOf(turned, mirrored))

        val (video, still) = items(factory.build(doc, emptySet())!!).map { it.effects.videoEffects }

        assertEquals(270f, (video.first() as ScaleAndRotateTransformation).rotationDegrees)
        assertTrue(video.last() is Presentation)
        assertEquals(-1f, (still.first() as ScaleAndRotateTransformation).scaleX)
        assertTrue(still.last() is Presentation)
    }

    @Test
    fun gradedClipGetsTheGradeAfterItsTransformAndBeforeTheFit() {
        val grade = ColorGrade(adjustments = Adjustments(exposure = 0.3f), filter = FilterChoice.builtin("mono"))
        val graded = clip("c1", video1, 0, 10_000_000).copy(transform = ClipTransform(rotationDegrees = 90), grade = grade)
        val doc = document(assets = listOf(video1), clips = listOf(graded))

        val effects = items(factory.build(doc, emptySet())!!).single().effects.videoEffects

        assertEquals(3, effects.size)
        assertTrue(effects[0] is ScaleAndRotateTransformation)
        val effect = effects[1] as ColorGradeEffect
        assertEquals(grade, effect.grade)
        assertSame(BuiltInLooks.lut("mono"), effect.lut)
        assertTrue(effects[2] is Presentation)
    }

    @Test
    fun identityGradeAddsNoEffect() {
        val doc = document(assets = listOf(video1, photo), clips = listOf(clip("c1", video1, 0, 10_000_000), clip("c2", photo, 0, 3_000_000)))

        val effects = items(factory.build(doc, emptySet())!!).flatMap { it.effects.videoEffects }

        assertTrue(effects.none { it is ColorGradeEffect })
    }

    @Test
    fun missingLutStillGrades() {
        val noLooks = CompositionFactory { null }
        val grade = ColorGrade(adjustments = Adjustments(contrast = 0.4f), filter = FilterChoice.lut("gone"))
        val doc = document(assets = listOf(photo), clips = listOf(clip("c1", photo, 0, 3_000_000).copy(grade = grade)))

        val effect = items(noLooks.build(doc, emptySet())!!).single().effects.videoEffects.filterIsInstance<ColorGradeEffect>().single()

        assertEquals(grade, effect.grade)
        assertNull(effect.lut)
    }

    @Test
    fun compositionToneMapsHdr() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        assertEquals(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL, factory.build(doc, emptySet())!!.hdrMode)
    }

    @Test
    fun exportTargetFitsIntoTheChosenSize() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        val effects = items(factory.build(doc, emptySet(), RenderTarget.Export(1440, 2560, 30))!!).single().effects.videoEffects

        // The preview stops at 720p; an export is made at the size chosen for it.
        assertEquals(Size(1440, 2560), effects.filterIsInstance<Presentation>().single().configure(1920, 1080))
    }

    @Test
    fun exportTargetGivesPhotosItsFrameRate() {
        val doc = document(assets = listOf(photo), clips = listOf(clip("c1", photo, 0, 3_000_000)))

        val item = items(factory.build(doc, emptySet(), RenderTarget.Export(1080, 1920, 60))!!).single()

        assertEquals(60, item.frameRate)
        assertTrue(item.effects.videoEffects.none { it is FrameDropEffect })
    }

    @Test
    fun exportTargetThinsVideoToItsFrameRateBeforeAnythingElse() {
        val graded = clip("c1", video1, 0, 10_000_000).copy(
            transform = ClipTransform(rotationDegrees = 90),
            grade = ColorGrade(adjustments = Adjustments(exposure = 0.3f)),
        )
        val doc = document(assets = listOf(video1), clips = listOf(graded))

        val effects = items(factory.build(doc, emptySet(), RenderTarget.Export(1080, 1920, 24))!!).single().effects.videoEffects

        assertEquals(4, effects.size)
        assertTrue(effects[0] is FrameDropEffect)
        assertTrue(effects[1] is ScaleAndRotateTransformation)
        assertTrue(effects[2] is ColorGradeEffect)
        assertTrue(effects[3] is Presentation)
    }

    @Test
    fun previewIsTheDefaultTarget_andNeverThinsFrames() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        val effects = items(factory.build(doc, emptySet())!!).single().effects.videoEffects

        assertTrue(effects.none { it is FrameDropEffect })
        assertEquals(Size(720, 1280), effects.filterIsInstance<Presentation>().single().configure(1920, 1080))
        assertEquals(effects.size, items(factory.build(doc, emptySet(), RenderTarget.Preview)!!).single().effects.videoEffects.size)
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
