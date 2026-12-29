package com.frameflow.studio.core.media.preview

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Effect
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.audio.ClipGainProcessor
import com.frameflow.studio.core.media.audio.GainCurve
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.effects.ClipEffect
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.media.render.CanvasFillEffect
import com.frameflow.studio.core.media.render.GainRamp
import com.frameflow.studio.core.media.render.GlitchEffect
import com.frameflow.studio.core.media.render.LayerCompositorSettings
import com.frameflow.studio.core.media.render.LayerFinishEffect
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.media.render.TransitionBlurEffect
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.addCaption
import com.frameflow.studio.core.model.addText
import com.frameflow.studio.core.model.extractAudio
import com.frameflow.studio.core.model.setClipFades
import com.frameflow.studio.core.model.setTrackOff
import com.frameflow.studio.core.model.setTransition
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompositionFactoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val locator by lazy {
        val root = folder.root
        MediaLocator(MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders")))
    }
    private val factory by lazy { CompositionFactory(BuiltInLutSource(), locator, TextRenderer(SystemFonts), Dispatchers.Unconfined) }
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
    fun offlineClipsBecomeGapsSoLaterClipsKeepTheirTime() {
        val doc = document(
            assets = listOf(video1, video2),
            clips = listOf(clip("c1", video1, 0, 10_000_000), clip("c2", video2, 0, 8_000_000)),
        )

        val (gap, later) = items(factory.build(doc, offlineAssetIds = setOf("v1"))!!)

        assertTrue(gap.isGap)
        assertEquals(10_000_000L, gap.durationUs)
        assertEquals(video2.uri, later.uri)
    }

    @Test
    fun allMainClipsOfflineGivesNoComposition() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .addAudio(music, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)

        assertNull(factory.build(doc, offlineAssetIds = setOf("v1")))
    }

    @Test
    fun mainTrackIsOneSequenceWithSoundAndPicture_fittedAgainAtTheEndForGaps() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        val composition = factory.build(doc, emptySet())!!

        assertEquals(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), composition.sequences.single().trackTypes)
        val fit = composition.effects.videoEffects.single() as Presentation
        assertEquals(Size(720, 1280), fit.configure(16, 16))
    }

    @Test
    fun textsAndCaptionsAreDrawnByOneOverlayAfterTheFit() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .addText(TextClip("t1", startUs = 1_000_000, durationUs = 2_000_000, text = "Title"), newTrackId = { "x1" }, nowMillis = 2)
            .addCaption(atUs = 0, newId = "q1", text = "A cue", newTrackId = { "x2" }, nowMillis = 3)

        val effects = factory.build(doc, emptySet())!!.effects.videoEffects

        assertEquals(2, effects.size)
        assertTrue(effects[0] is Presentation)
        assertTrue(effects[1] is OverlayEffect)
    }

    @Test
    fun transitionGivesClockThenLayersThenAudio() {
        val doc = joined(TransitionKind.DISSOLVE).addAudio(music, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)

        val composition = factory.build(doc, emptySet())!!

        val audioAndVideo = setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
        assertEquals(
            listOf(setOf(C.TRACK_TYPE_VIDEO), audioAndVideo, audioAndVideo, setOf(C.TRACK_TYPE_AUDIO)),
            composition.sequences.map { it.trackTypes },
        )
        val clock = composition.sequences[0].editedMediaItems.single()
        val picture = clock.mediaItem.localConfiguration!!
        assertTrue(picture.uri.toString().startsWith("data:image/png;base64,"))
        assertEquals(MimeTypes.IMAGE_PNG, picture.mimeType)
        assertEquals(17_000L, picture.imageDurationMs)
        assertEquals(30, clock.frameRate)
        // The transition layer holds the head of c2; the main track both clips.
        assertEquals(listOf("c2"), composition.sequences[1].editedMediaItems.filterNot { it.isFiller }.map { it.mediaItem.mediaId })
        assertEquals(listOf("c1", "c2"), composition.sequences[2].editedMediaItems.map { it.mediaItem.mediaId })
        assertTrue(composition.videoCompositorSettings is LayerCompositorSettings)
    }

    @Test
    fun layeredPreviewFillsTheGapsOfAVideoLayerWithTheFiller() {
        val composition = factory.build(joined(TransitionKind.DISSOLVE), emptySet())!!

        // c2's head plays 9–10 s. Media3's preview cannot take a layer from video to a gap, so the
        // black filler, never shown, plays on the rest of the transition layer.
        val heads = composition.sequences[1].editedMediaItems
        assertEquals(listOf(PreviewFiller.MEDIA_ID, "c2", PreviewFiller.MEDIA_ID), heads.map { it.mediaItem.mediaId })
        assertTrue(heads.none { it.isGap })
        val fillers = heads.filter { it.isFiller }
        assertEquals(listOf(9_000_000L, 7_000_000L), fillers.map { it.mediaItem.clippingConfiguration.endPositionUs })
        assertTrue(fillers.all { it.uri == PreviewFiller.URI && it.mediaItem.clippingConfiguration.startPositionUs == 0L })
        assertTrue(fillers.all { it.durationUs == PreviewFiller.DURATION_US && it.effects.videoEffects.isEmpty() })
        assertEquals(17_000_000L, heads.sumOf { it.presentationDurationUs })
    }

    @Test
    fun aLongGapIsFilledInPiecesNoLongerThanTheFiller() {
        val long = video("v3", durationUs = 70_000_000)
        val doc = document(assets = listOf(long, video2), clips = listOf(clip("c1", long, 0, 70_000_000), clip("c2", video2, 0, 8_000_000)))
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 1_000_000), nowMillis = 2)

        val heads = factory.build(doc, emptySet())!!.sequences[1].editedMediaItems

        // c2's head plays 69–70 s.
        assertEquals(
            listOf(30_000_000L, 30_000_000L, 9_000_000L),
            heads.takeWhile { it.isFiller }.map { it.mediaItem.clippingConfiguration.endPositionUs },
        )
    }

    @Test
    fun layeredPreviewPlaysThePhotosAndVideosOfALayerApart() {
        // A photo for 3 s then c2 (8 s), joined by a 1 s dissolve at 2–3 s: 10 s in all.
        val doc = document(assets = listOf(photo, video2), clips = listOf(Clip("c1", photo.id, 0, 0, 3_000_000), clip("c2", video2, 0, 8_000_000)))
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 1_000_000), nowMillis = 2)

        val composition = factory.build(doc, emptySet())!!

        // The clock; c2's head; the main track's video under the filler while the photo shows; its photo.
        assertEquals(4, composition.sequences.size)
        val (heads, mainVideo, mainPhoto) = composition.sequences.drop(1)
        assertEquals(listOf(PreviewFiller.MEDIA_ID, "c2", PreviewFiller.MEDIA_ID), heads.editedMediaItems.map { it.mediaItem.mediaId })
        assertEquals(listOf(PreviewFiller.MEDIA_ID, "c2"), mainVideo.editedMediaItems.map { it.mediaItem.mediaId })
        assertEquals(3_000_000L, mainVideo.editedMediaItems.first().mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(setOf(C.TRACK_TYPE_VIDEO), mainPhoto.trackTypes)
        val (picture, gap) = mainPhoto.editedMediaItems
        assertEquals("c1", picture.mediaItem.mediaId)
        assertTrue(gap.isGap)
        assertEquals(7_000_000L, gap.durationUs)
        // Each input shows only its own kind: the filler under the photo, and the gap after it, are hidden.
        val settings = composition.videoCompositorSettings as LayerCompositorSettings
        assertEquals(0f, settings.getOverlaySettings(2, 1_000_000).alphaScale, 0f)
        assertEquals(1f, settings.getOverlaySettings(3, 1_000_000).alphaScale, 0f)
        assertEquals(1f, settings.getOverlaySettings(2, 5_000_000).alphaScale, 0f)
        assertEquals(0f, settings.getOverlaySettings(3, 5_000_000).alphaScale, 0f)
    }

    @Test
    fun layeredPreviewStartsATrimmedLayerVideoAtItsKeyFrame_andDropsWhatComesBeforeTheTrim() {
        val composition = factory.build(joined(TransitionKind.DISSOLVE), emptySet())!!

        // The rest of c2 plays 1 s into its file from 10 s. Started exactly there, Media3's preview
        // would wait for the layer's previous clip to end first, which a layer under the clock never does.
        val rest = composition.sequences[2].editedMediaItems.last()
        assertEquals(1_000_000L, rest.mediaItem.clippingConfiguration.startPositionUs)
        assertTrue(rest.mediaItem.clippingConfiguration.startsAtKeyFrame)
        assertEquals(10_000_000L, (rest.effects.videoEffects.first() as LeadInDropEffect).firstFrameUs)
    }

    @Test
    fun aLayerVideoFromTheStartOfItsFileIsPlayedAsItIs() {
        val composition = factory.build(joined(TransitionKind.DISSOLVE), emptySet())!!

        val fromTheStart = composition.sequences.drop(1).flatMap { it.editedMediaItems }
            .filter { !it.isGap && it.mediaItem.clippingConfiguration.startPositionUs == 0L }
        assertEquals(listOf(PreviewFiller.MEDIA_ID, "c2", PreviewFiller.MEDIA_ID, "c1"), fromTheStart.map { it.mediaItem.mediaId })
        assertTrue(fromTheStart.none { it.mediaItem.clippingConfiguration.startsAtKeyFrame })
        assertTrue(fromTheStart.flatMap { it.effects.videoEffects }.none { it is LeadInDropEffect })
    }

    @Test
    fun exportsAndOneLayerPreviewsStartTrimmedVideosExactly() {
        val export = factory.build(joined(TransitionKind.DISSOLVE), emptySet(), RenderTarget.Export(1080, 1920, 30))!!
        val oneLayer = factory.build(document(assets = listOf(video1), clips = listOf(clip("c1", video1, 2_000_000, 10_000_000))), emptySet())!!

        val trimmed = (export.sequences + oneLayer.sequences).flatMap { it.editedMediaItems }
            .filter { !it.isGap && it.mediaItem.clippingConfiguration.startPositionUs > 0 }
        assertEquals(2, trimmed.size)
        assertTrue(trimmed.none { it.mediaItem.clippingConfiguration.startsAtKeyFrame })
        assertTrue(trimmed.flatMap { it.effects.videoEffects }.none { it is LeadInDropEffect })
    }

    @Test
    fun layeredExportKeepsItsGaps() {
        val composition = factory.build(joined(TransitionKind.DISSOLVE), emptySet(), RenderTarget.Export(1080, 1920, 30))!!

        assertEquals(listOf(true, false, true), composition.sequences[1].editedMediaItems.map { it.isGap })
        assertTrue(composition.sequences.flatMap { it.editedMediaItems }.none { it.isFiller })
    }

    @Test
    fun oneLayerHasNoClock() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .addAudio(music, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)

        val composition = factory.build(doc, emptySet())!!

        assertEquals(listOf(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), setOf(C.TRACK_TYPE_AUDIO)), composition.sequences.map { it.trackTypes })
        assertSame(VideoCompositorSettings.DEFAULT, composition.videoCompositorSettings)
    }

    @Test
    fun aCanvasColourIsSetBehindThePictureBeforeTheTexts() {
        val plain = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .addText(TextClip("t1", startUs = 1_000_000, durationUs = 2_000_000, text = "Title"), newTrackId = { "x1" }, nowMillis = 2)
        val doc = plain.copy(canvas = plain.canvas.copy(backgroundArgb = 0xFFF0715F))

        val effects = factory.build(doc, emptySet())!!.effects.videoEffects

        assertEquals(listOf(Presentation::class, CanvasFillEffect::class, OverlayEffect::class), effects.map { it::class })
        assertEquals(0xFFF0715F.toInt(), (effects[1] as CanvasFillEffect).argb)
        // Black, as a project starts, is what an empty part of the frame already shows.
        assertTrue(factory.build(plain, emptySet())!!.effects.videoEffects.none { it is CanvasFillEffect })
    }

    @Test
    fun aTransitionPartIsSetOverTheCanvasColour() {
        val joined = joined(TransitionKind.BLUR)
        val coloured = factory.build(joined.copy(canvas = joined.canvas.copy(backgroundArgb = 0xFF1F4FD1)), emptySet())!!
        val plain = factory.build(joined, emptySet())!!

        fun finishOf(composition: Composition) =
            composition.sequences[1].editedMediaItems.single { it.mediaItem.mediaId == "c2" }.effects.videoEffects.last() as LayerFinishEffect

        // Its letterbox is the canvas, as the clips' around it.
        assertEquals(0xFF1F4FD1.toInt(), finishOf(coloured).backdropArgb)
        assertEquals(0xFF000000.toInt(), finishOf(plain).backdropArgb)
    }

    @Test
    fun transitionPartsAreFinishedAfterTheFit() {
        val composition = factory.build(joined(TransitionKind.BLUR), emptySet())!!

        val head = composition.sequences[1].editedMediaItems.single { it.mediaItem.mediaId == "c2" }
        val (outgoing, rest) = composition.sequences[2].editedMediaItems
        assertEquals(
            listOf(Presentation::class, TransitionBlurEffect::class, LayerFinishEffect::class),
            head.effects.videoEffects.takeLast(3).map { it::class },
        )
        assertEquals(
            listOf(Presentation::class, TransitionBlurEffect::class, LayerFinishEffect::class),
            outgoing.effects.videoEffects.takeLast(3).map { it::class },
        )
        // After its transition in, the rest of c2 is an ordinary clip.
        assertTrue(rest.effects.videoEffects.last() is Presentation)
    }

    @Test
    fun glitchIsDrawnBeforeTheFinish() {
        val composition = factory.build(joined(TransitionKind.GLITCH), emptySet())!!

        val head = composition.sequences[1].editedMediaItems.single { it.mediaItem.mediaId == "c2" }
        assertEquals(
            listOf(Presentation::class, GlitchEffect::class, LayerFinishEffect::class),
            head.effects.videoEffects.takeLast(3).map { it::class },
        )
    }

    @Test
    fun musicLaneIsAnAudioOnlySequence() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .addAudio(music, atUs = 2_000_000, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)

        val composition = factory.build(doc, emptySet())!!

        assertEquals(2, composition.sequences.size)
        val lane = composition.sequences[1]
        assertEquals(setOf(C.TRACK_TYPE_AUDIO), lane.trackTypes)
        val (gap, song) = lane.editedMediaItems
        assertTrue(gap.isGap)
        assertEquals(2_000_000L, gap.durationUs)
        assertEquals(music.uri, song.uri)
        assertEquals(0L, song.mediaItem.clippingConfiguration.startPositionUs)
        assertEquals(8_000_000L, song.mediaItem.clippingConfiguration.endPositionUs)
        assertEquals(20_000_000L, song.durationUs)
    }

    @Test
    fun extractedSoundRemovesTheVideo() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .extractAudio("c1", newId = "s1", newTrackId = { "a1" }, nowMillis = 2)

        val composition = factory.build(doc, emptySet())!!

        val picture = items(composition).single()
        assertEquals(0f, picture.gain().volume)
        val sound = composition.sequences[1].editedMediaItems.single()
        assertEquals(video1.uri, sound.uri)
        assertTrue(sound.removeVideo)
        assertFalse(sound.removeAudio)
        assertEquals(1f, sound.gain().volume)
    }

    @Test
    fun mutedMainTrackGetsZeroGain() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .let { it.setTrackOff(it.timeline.mainTrack!!.id, off = true, nowMillis = 2) }

        assertEquals(0f, items(factory.build(doc, emptySet())!!).single().gain().volume)
    }

    @Test
    fun fadesBecomeAGainCurve() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000).copy(volume = 0.8f)))
            .setClipFades("c1", fadeInUs = 1_000_000, fadeOutUs = 2_000_000, nowMillis = 2)

        val curve = items(factory.build(doc, emptySet())!!).single().gain()

        assertEquals(0.8f, curve.volume)
        assertEquals(listOf(GainRamp(0, 1_000_000, rising = true), GainRamp(8_000_000, 2_000_000, rising = false)), curve.ramps)
    }

    @Test
    fun ownedMediaPlaysFromItsFile() {
        val recording = music.copy(id = "r1", uri = "ff-project:rec-1.m4a")
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))
            .addAudio(recording, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)

        val sound = factory.build(doc, emptySet())!!.sequences[1].editedMediaItems.first()

        assertEquals(File(folder.root, "projects/p/media/rec-1.m4a").toURI().path, sound.mediaItem.localConfiguration!!.uri.path)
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
    fun everyPieceWithSoundGetsItsGain_andSilentOnesNone() {
        val silent = video("v3", durationUs = 4_000_000).copy(hasAudio = false)
        val doc = document(
            assets = listOf(video1, video2, silent, photo),
            clips = listOf(
                clip("c1", video1, 0, 10_000_000).copy(volume = 0.5f),
                clip("c2", video2, 0, 8_000_000),
                clip("c3", silent, 0, 4_000_000),
                clip("c4", photo, 0, 3_000_000),
            ),
        )

        val (quiet, normal, mute, still) = items(factory.build(doc, emptySet())!!)

        assertEquals(0.5f, quiet.gain().volume)
        assertEquals(GainCurve(1f, emptyList()), normal.gain())
        assertTrue(mute.effects.audioProcessors.isEmpty())
        assertTrue(still.effects.audioProcessors.isEmpty())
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

        assertEquals(4, effects.size)
        assertTrue(effects[0] is ScaleAndRotateTransformation)
        assertTrue(effects[1] is PreFitEffect)
        val effect = effects[2] as ColorGradeEffect
        assertEquals(grade, effect.grade)
        assertSame(BuiltInLooks.lut("mono"), effect.lut)
        assertTrue(effects[3] is Presentation)
    }

    @Test
    fun largeClipIsShrunkBeforeItsColourAndEffects() {
        val large = video1.copy(width = 3840, height = 2160)
        val graded = clip("c1", large, 0, 10_000_000).copy(
            transform = ClipTransform(rotationDegrees = 90),
            grade = ColorGrade(adjustments = Adjustments(exposure = 0.3f)),
            effects = listOf(EffectChoice(EffectKind.BLUR)),
        )
        val doc = document(assets = listOf(large), clips = listOf(graded))

        val effects = items(factory.build(doc, emptySet())!!).single().effects.videoEffects

        assertPreFitBeforeColourAndEffects(effects)
    }

    @Test
    fun photoItemsGetThePreFitToo() {
        val graded = clip("c1", photo, 0, 3_000_000).copy(
            transform = ClipTransform(rotationDegrees = 90),
            grade = ColorGrade(adjustments = Adjustments(exposure = 0.3f)),
            effects = listOf(EffectChoice(EffectKind.BLUR)),
        )
        val doc = document(assets = listOf(photo), clips = listOf(graded))

        val effects = items(factory.build(doc, emptySet())!!).single().effects.videoEffects

        assertPreFitBeforeColourAndEffects(effects)
    }

    @Test
    fun anEffectAtZeroAddsNoPass() {
        val clip = clip("c1", video1, 0, 3_000_000).copy(
            effects = listOf(EffectChoice(EffectKind.BLUR, intensity = 0f), EffectChoice(EffectKind.GLOW, intensity = 0.5f)),
        )
        val doc = document(assets = listOf(video1), clips = listOf(clip))

        val passes = items(factory.build(doc, emptySet(), RenderTarget.Export(1080, 1920, 30))!!).single().effects.videoEffects.filterIsInstance<ClipEffect>()

        assertEquals(listOf(EffectKind.GLOW), passes.map { it.choice.kind })
    }

    /** One pre-fit, right after the clip's own turn and before its grade and its effects. */
    private fun assertPreFitBeforeColourAndEffects(effects: List<Effect>) {
        val preFit = effects.indexOfFirst { it is PreFitEffect }
        assertEquals(1, effects.count { it is PreFitEffect })
        assertTrue(effects[preFit - 1] is ScaleAndRotateTransformation)
        assertTrue(preFit < effects.indexOfFirst { it is ColorGradeEffect })
        assertTrue(preFit < effects.indexOfFirst { it is ClipEffect })
    }

    @Test
    fun exportBuildTakesItsLutsFromTheMapItWasGiven() = runTest {
        val reads = CountingLuts()
        val counted = CompositionFactory(reads, locator, TextRenderer(SystemFonts), Dispatchers.Unconfined)
        val grade = ColorGrade(adjustments = Adjustments(contrast = 0.4f), filter = FilterChoice.lut("mine"))
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000).copy(grade = grade)))
        val plan = RenderPlanner.plan(doc, emptySet())

        val luts = counted.readLuts(plan)
        val effect = items(counted.build(plan, doc.canvas, doc.id, RenderTarget.Export(1080, 1920, 30), luts = luts)!!)
            .single().effects.videoEffects.filterIsInstance<ColorGradeEffect>().single()

        assertEquals(1, reads.calls)
        assertSame(luts.getValue(grade.filter!!), effect.lut)
    }

    @Test
    fun readLutsReadsEachFilterOnce() = runTest {
        val reads = CountingLuts()
        val counted = CompositionFactory(reads, locator, TextRenderer(SystemFonts), Dispatchers.Unconfined)
        val grade = ColorGrade(filter = FilterChoice.lut("mine"))
        val doc = document(
            assets = listOf(video1, video2),
            clips = listOf(clip("c1", video1, 0, 10_000_000).copy(grade = grade), clip("c2", video2, 0, 8_000_000).copy(grade = grade)),
        )

        val luts = counted.readLuts(RenderPlanner.plan(doc, emptySet()))

        assertEquals(1, reads.calls)
        assertEquals(setOf(grade.filter), luts.keys)
    }

    /** A LUT source that counts its reads, and answers every imported filter with one built-in look. */
    private class CountingLuts : LutSource {
        var calls = 0

        override fun lut(choice: FilterChoice): Lut3d? {
            calls++
            return BuiltInLooks.lut("mono")
        }
    }

    @Test
    fun identityGradeAddsNoEffect() {
        val doc = document(assets = listOf(video1, photo), clips = listOf(clip("c1", video1, 0, 10_000_000), clip("c2", photo, 0, 3_000_000)))

        val effects = items(factory.build(doc, emptySet())!!).flatMap { it.effects.videoEffects }

        assertTrue(effects.none { it is ColorGradeEffect })
    }

    @Test
    fun missingLutStillGrades() {
        val noLooks = CompositionFactory({ null }, locator, TextRenderer(SystemFonts), Dispatchers.Unconfined)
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
        assertTrue(item.effects.videoEffects.none { it is FrameCapEffect })
    }

    @Test
    fun exportTargetThinsVideoToItsFrameRateBeforeAnythingElse() {
        val graded = clip("c1", video1, 0, 10_000_000).copy(
            transform = ClipTransform(rotationDegrees = 90),
            grade = ColorGrade(adjustments = Adjustments(exposure = 0.3f)),
        )
        val doc = document(assets = listOf(video1), clips = listOf(graded))

        val effects = items(factory.build(doc, emptySet(), RenderTarget.Export(1080, 1920, 24))!!).single().effects.videoEffects

        assertEquals(5, effects.size)
        assertEquals(24, (effects[0] as FrameCapEffect).maxFrameRate)
        assertTrue(effects[1] is ScaleAndRotateTransformation)
        assertTrue(effects[2] is PreFitEffect)
        assertTrue(effects[3] is ColorGradeEffect)
        assertTrue(effects[4] is Presentation)
    }

    @Test
    fun previewIsTheDefaultTarget_andNeverThinsFrames() {
        val doc = document(assets = listOf(video1), clips = listOf(clip("c1", video1, 0, 10_000_000)))

        val effects = items(factory.build(doc, emptySet())!!).single().effects.videoEffects

        assertTrue(effects.none { it is FrameCapEffect })
        assertEquals(Size(720, 1280), effects.filterIsInstance<Presentation>().single().configure(1920, 1080))
        assertEquals(effects.size, items(factory.build(doc, emptySet(), RenderTarget.Preview)!!).single().effects.videoEffects.size)
    }

    /** c1 (10 s) then c2 (8 s), joined by a 1 s transition of [kind]: 17 s in all. */
    private fun joined(kind: TransitionKind): ProjectDocument =
        document(assets = listOf(video1, video2), clips = listOf(clip("c1", video1, 0, 10_000_000), clip("c2", video2, 0, 8_000_000)))
            .setTransition("c2", Transition(kind, 1_000_000), nowMillis = 2)

    private fun items(composition: androidx.media3.transformer.Composition): List<EditedMediaItem> =
        composition.sequences.first().editedMediaItems

    private val EditedMediaItem.isGap: Boolean get() = mediaItem.localConfiguration == null

    private val EditedMediaItem.isFiller: Boolean get() = mediaItem.mediaId == PreviewFiller.MEDIA_ID

    private val EditedMediaItem.uri: String get() = mediaItem.localConfiguration!!.uri.toString()

    private fun EditedMediaItem.gain() = (effects.audioProcessors.single() as ClipGainProcessor).curve

    private val music = MediaAsset(
        id = "s1",
        uri = "content://media/external/audio/media/1",
        kind = MediaKind.AUDIO,
        displayName = "song.m4a",
        durationUs = 20_000_000,
        hasAudio = true,
    )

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
