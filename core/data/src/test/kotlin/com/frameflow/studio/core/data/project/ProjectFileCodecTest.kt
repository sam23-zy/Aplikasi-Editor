package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.data.testAudio
import com.frameflow.studio.core.data.testDocument
import com.frameflow.studio.core.data.testImage
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.setClipGrade
import com.frameflow.studio.core.model.ToneCurves
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.HslShift
import com.frameflow.studio.core.model.HslBand
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.appendAssets
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import org.junit.Test

class ProjectFileCodecTest {
    @Test
    fun encodeThenDecode_returnsTheDocument() {
        val doc = testDocument().appendAssets(listOf(testVideo("v1")), 3_000_000, { "c1" }, 2_000)

        assertEquals(doc, ProjectFileCodec.decode(ProjectFileCodec.encode(doc, exportedAtMillis = 9_000)))
    }

    @Test
    fun fileName_replacesCharactersFileSystemsReject() {
        assertEquals("a_b_c.ffproj", ProjectFileCodec.fileNameFor("a/b:c"))
        assertEquals("Holiday 2026.ffproj", ProjectFileCodec.fileNameFor("  Holiday 2026  "))
        assertEquals("project.ffproj", ProjectFileCodec.fileNameFor("///"))
    }

    @Test
    fun decode_acceptsVideoAndPhotoClips() {
        val ids = listOf("c1", "c2").iterator()
        val doc = testDocument().appendAssets(listOf(testVideo("v1"), testImage("i1")), 3_000_000, { ids.next() }, 2_000)

        assertEquals(doc, ProjectFileCodec.decode(ProjectFileCodec.encode(doc, exportedAtMillis = 9_000)))
    }

    @Test
    fun decode_rejectsDamagedProjectsTheEditorCannotOpen() {
        val ids = listOf("c1", "c2").iterator()
        val doc = testDocument().appendAssets(listOf(testVideo("v1"), testImage("i1")), 3_000_000, { ids.next() }, 2_000)
        val track = doc.timeline.mainTrack!!
        val (video, photo) = track.clips
        fun changed(change: (Clip) -> Clip, clip: Clip = video) =
            doc.copy(timeline = Timeline(listOf(track.copy(clips = track.clips.map { if (it == clip) change(it) else it }))))
        val week = 7L * 24 * 60 * 60 * 1_000_000

        val damaged = mapOf(
            "no frame rate" to doc.copy(canvas = doc.canvas.copy(frameRate = 0)),
            "a frame rate no video has" to doc.copy(canvas = doc.canvas.copy(frameRate = 100_000)),
            "a video without a length" to doc.copy(assets = listOf(doc.assets[0].copy(durationUs = 0), doc.assets[1])),
            "two media with one id" to doc.copy(assets = doc.assets + doc.assets[0].copy(uri = "content://other")),
            "app media outside its project" to doc.copy(assets = listOf(doc.assets[0].copy(uri = "ff-project:../x"), doc.assets[1])),
            "a sound that is not a word" to doc.copy(assets = listOf(doc.assets[0], doc.assets[1].copy(uri = "ff-sound:../x"))),
            "a built-in sound that is a picture" to doc.copy(assets = listOf(doc.assets[0], doc.assets[1].copy(uri = "ff-sound:whoosh"))),
            "two clips with one id" to changed({ it.copy(id = photo.id) }),
            "a clip of media the project does not hold" to changed({ it.copy(assetId = "gone") }),
            "a clip placed before the start" to changed({ it.copy(startUs = -1) }),
            "a clip placed more than a week in" to changed({ it.copy(startUs = week + 1) }),
            "a clip trimmed before its media starts" to changed({ it.copy(sourceStartUs = -1) }),
            "a clip that ends before it starts" to changed({ it.copy(sourceStartUs = 2_000_000, sourceEndUs = 1_000_000) }),
            "a photo shown for less than a millisecond" to changed({ it.copy(sourceEndUs = it.sourceStartUs + 999) }, photo),
            "a clip played at no speed" to changed({ it.copy(speed = 0f) }),
            "a clip played backwards" to changed({ it.copy(speed = -1f) }),
            "a clip longer than a week" to changed({ it.copy(sourceEndUs = week + 1) }),
            "a clip turned by 45 degrees" to changed({ it.copy(transform = ClipTransform(rotationDegrees = 45)) }),
            "a crop whose left is past its right" to changed({ it.copy(transform = ClipTransform(crop = CropRect(0.6f, 0f, 0.5f, 1f))) }),
            "a crop thinner than 5%" to changed({ it.copy(transform = ClipTransform(crop = CropRect(0f, 0f, 0.04f, 1f))) }),
            "a crop outside the picture" to changed({ it.copy(transform = ClipTransform(crop = CropRect(-0.5f, 0f, 1f, 1f))) }),
            "a clip slower than a quarter speed" to changed({ it.copy(speed = 0.2f) }),
            "a clip faster than four times" to changed({ it.copy(speed = 5f) }),
            "a clip louder than 200%" to changed({ it.copy(volume = 2.5f) }),
            "a clip with a negative volume" to changed({ it.copy(volume = -0.1f) }),
            "an exposure beyond its range" to changed({ it.copy(grade = ColorGrade(adjustments = Adjustments(exposure = 2f))) }),
            "an HSL shift beyond 100%" to changed({ it.copy(grade = ColorGrade(hsl = mapOf(HslBand.RED to HslShift(hue = 2f)))) }),
            "an unsorted curve" to changed({
                it.copy(grade = ColorGrade(curves = ToneCurves(master = listOf(CurvePoint(0f, 0f), CurvePoint(0.7f, 0.5f), CurvePoint(0.3f, 0.5f), CurvePoint(1f, 1f)))))
            }),
            "a look of an unknown kind" to changed({ it.copy(grade = ColorGrade(filter = FilterChoice("evil:x"))) }),
        )
        val photoProject = testDocument(type = ProjectType.PHOTO).copy(assets = listOf(testImage("base"), testImage("logo"), testVideo("clip")))
        val layer = ImageLayer(id = "L1", assetId = "logo")
        fun layered(vararg layers: ImageLayer) = photoProject.copy(photo = PhotoEdit(layers = layers.toList()))
        val damagedPhotos = mapOf(
            "a layer of media the project does not hold" to layered(layer.copy(assetId = "gone")),
            "a layer showing a video" to layered(layer.copy(assetId = "clip")),
            "two layers with one id" to layered(layer, layer.copy(centerX = 0.2f)),
            "more than twenty layers" to layered(*Array(21) { layer.copy(id = "L$it") }),
            "a layer more than opaque" to layered(layer.copy(opacity = 1.5f)),
            "a photo turned by 45 degrees" to photoProject.copy(photo = PhotoEdit(transform = ClipTransform(rotationDegrees = 45))),
            "a photo with a broken grade" to photoProject.copy(photo = PhotoEdit(grade = ColorGrade(adjustments = Adjustments(sharpness = -1f)))),
        )

        val dissolve = Transition(TransitionKind.DISSOLVE, 500_000)
        val music = Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 0, 0, 4_000_000)))
        val title = TextClip("t1", 0, 2_000_000, "Hi")
        val text = Track("x1", TrackKind.TEXT, texts = listOf(title))
        val captions = Track("cc", TrackKind.CAPTIONS, texts = listOf(TextClip("q1", 0, 1_000_000, "Hey")), captionStyle = CaptionStyle())
        val multi = doc.copy(assets = doc.assets + testAudio("s1"))
        fun tracks(vararg extra: Track, main: Track = track) = multi.copy(timeline = Timeline(listOf(main) + extra))
        fun audioClip(change: (Clip) -> Clip) = tracks(music.copy(clips = music.clips.map(change)))
        fun textItem(on: Track = text, change: (TextClip) -> TextClip) = tracks(on.copy(texts = on.texts.map(change)))
        val damagedTracks = mapOf(
            "a transition on an audio clip" to audioClip { it.copy(transitionIn = dissolve) },
            "a three-second transition" to changed({ it.copy(transitionIn = Transition(TransitionKind.DISSOLVE, 3_000_000)) }, photo),
            "an eleven-second fade" to audioClip { it.copy(sourceEndUs = 30_000_000, fadeInUs = 11_000_000) },
            "fades longer than their clip" to audioClip { it.copy(fadeInUs = 3_000_000, fadeOutUs = 2_000_000) },
            "a negative fade" to audioClip { it.copy(fadeOutUs = -1) },
            "two caption tracks" to tracks(captions, captions.copy(id = "cc2", texts = listOf(TextClip("q2", 0, 1_000_000, "Yo")))),
            "seven audio tracks" to tracks(*Array(7) { i -> Track("a$i", TrackKind.AUDIO, listOf(Clip("m$i", "s1", 0, 0, 1_000_000))) }),
            "two main tracks" to tracks(track.copy(id = "main2", clips = listOf(video.copy(id = "c9")))),
            "a text on an audio track" to tracks(music.copy(texts = listOf(title))),
            "a clip on a text track" to tracks(text.copy(clips = listOf(Clip("m9", "s1", 0, 0, 1_000_000)))),
            "an audio-track clip using a photo" to audioClip { it.copy(assetId = photo.assetId) },
            "an audio-track clip of a video without sound" to audioClip { it.copy(assetId = video.assetId) },
            "a main clip of a song" to tracks(main = track.copy(clips = track.clips.map { if (it == video) it.copy(assetId = "s1") else it })),
            "overlapping clips on one lane" to tracks(music.copy(clips = music.clips + Clip("m2", "s1", 3_000_000, 0, 2_000_000))),
            "an unsorted lane" to tracks(music.copy(clips = listOf(Clip("m2", "s1", 5_000_000, 0, 1_000_000)) + music.clips)),
            "overlapping texts on one lane" to tracks(text.copy(texts = listOf(title, title.copy(id = "t2", startUs = 1_000_000)))),
            "a 501-character text" to textItem { it.copy(text = "a".repeat(501)) },
            "a 301-character cue" to textItem(captions) { it.copy(text = "a".repeat(301)) },
            "a caption style on a text track" to tracks(text.copy(captionStyle = CaptionStyle())),
            "a broken caption style" to tracks(captions.copy(captionStyle = CaptionStyle(offset = 1f))),
            "a text style with size 0.5" to textItem { it.copy(style = TextStyle(size = 0.5f)) },
            "a placement with scale 20" to textItem { it.copy(placement = LayerPlacement(scale = 20f)) },
            "a clip and a text sharing an id" to textItem { it.copy(id = video.id) },
            "two tracks with one id" to tracks(music, text.copy(id = "a1")),
        )

        val sound = tracks(text, captions, music)
        assertEquals(sound, ProjectFileCodec.decode(ProjectFileCodec.encode(sound, exportedAtMillis = 9_000)), "the undamaged tracks open")

        for ((damage, document) in damaged + damagedPhotos + damagedTracks) {
            assertFailsWith<InvalidProjectFileException>(damage) {
                ProjectFileCodec.decode(ProjectFileCodec.encode(document, exportedAtMillis = 9_000))
            }
        }
    }

    @Test
    fun decode_acceptsMultitrackProjectsAndNormalizesTheMainTrack() {
        val ids = listOf("c1", "c2").iterator()
        val doc = testDocument().appendAssets(listOf(testVideo("v1"), testVideo("v2")), 3_000_000, { ids.next() }, 2_000)
        val main = doc.timeline.mainTrack!!
        val gappy = main.copy(
            clips = listOf(main.clips[0], main.clips[1].copy(startUs = 9_000_000, transitionIn = Transition(TransitionKind.DISSOLVE, 2_000_000))),
        )
        val music = Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 1_000_000, 0, 4_000_000, fadeOutUs = 1_000_000)))
        val text = Track("x1", TrackKind.TEXT, texts = listOf(TextClip("t1", 0, 2_000_000, "Hi")))
        val captions = Track("cc", TrackKind.CAPTIONS, texts = listOf(TextClip("q1", 0, 1_000_000, "Hey")), captionStyle = CaptionStyle())
        val owned = listOf(testAudio("s2", uri = "ff-project:rec-a1.m4a"), testAudio("s3", uri = "ff-sound:whoosh"))
        val written = doc.copy(assets = doc.assets + testAudio("s1") + owned, timeline = Timeline(listOf(gappy, text, captions, music)))

        val decoded = ProjectFileCodec.decode(ProjectFileCodec.encode(written, exportedAtMillis = 9_000))

        assertEquals(3_000_000L, decoded.timeline.mainTrack!!.clips[1].startUs, "packed: 5 s less its 2 s dissolve")
        assertEquals(written.copy(timeline = Timeline(listOf(gappy.packed(), text, captions, music))), decoded)
    }

    @Test
    fun decode_acceptsTransformedClips() {
        val ids = listOf("c1", "c2").iterator()
        val doc = testDocument().appendAssets(listOf(testVideo("v1"), testVideo("v2")), 3_000_000, { ids.next() }, 2_000)
        val track = doc.timeline.mainTrack!!
        val turned = ClipTransform(270, flipHorizontal = true, flipVertical = true, crop = CropRect(0.25f, 0.25f, 0.75f, 0.75f))
        val edited = track.copy(
            clips = listOf(
                track.clips[0].copy(speed = 0.25f, volume = 0f, transform = turned),
                track.clips[1].copy(speed = 4f, volume = 2f),
            ),
        ).packed()
        val transformed = doc.copy(timeline = Timeline(listOf(edited)))

        assertEquals(transformed, ProjectFileCodec.decode(ProjectFileCodec.encode(transformed, exportedAtMillis = 9_000)))
    }

    @Test
    fun decode_acceptsGradedClipsAndEditedPhotos() {
        val ids = listOf("c1", "c2").iterator()
        val doc = testDocument().appendAssets(listOf(testVideo("v1"), testImage("i1")), 3_000_000, { ids.next() }, 2_000)
        val grade = ColorGrade(
            adjustments = Adjustments(exposure = -1f, sharpness = 1f, vignette = 1f),
            hsl = mapOf(HslBand.MAGENTA to HslShift(-1f, 1f, -1f)),
            curves = ToneCurves(blue = listOf(CurvePoint(0f, 1f), CurvePoint(1f, 0f))),
            filter = FilterChoice.lut("x_1-Y", intensity = 0f),
        )
        val graded = doc.setClipGrade("c1", grade, 3_000).setClipGrade("c2", grade, 3_000)
        assertEquals(graded, ProjectFileCodec.decode(ProjectFileCodec.encode(graded, exportedAtMillis = 9_000)))

        val photo = testDocument(type = ProjectType.PHOTO).copy(assets = listOf(testImage("base"), testImage("logo")))
            .copy(
                photo = PhotoEdit(
                    transform = ClipTransform(rotationDegrees = 180, flipHorizontal = true),
                    grade = grade,
                    layers = listOf(ImageLayer(id = "L1", assetId = "logo", centerX = -0.5f, centerY = 1.5f, width = 4f, rotationDegrees = 180f, opacity = 0f)),
                ),
            )
        assertEquals(photo, ProjectFileCodec.decode(ProjectFileCodec.encode(photo, exportedAtMillis = 9_000)))
    }

    @Test
    fun decode_rejectsAnHslValueThatIsNotANumber() {
        val photo = testDocument(type = ProjectType.PHOTO).copy(assets = listOf(testImage("base")))
            .copy(photo = PhotoEdit(grade = ColorGrade(hsl = mapOf(HslBand.GREEN to HslShift(hue = 0.25f)))))
        val text = ProjectFileCodec.encode(photo, exportedAtMillis = 9_000)
        assertEquals(photo, ProjectFileCodec.decode(text))

        val damaged = text.replace("\"hue\":0.25", "\"hue\":NaN")
        assertNotEquals(text, damaged)
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode(damaged) }
    }

    @Test
    fun decode_rejectsOtherFiles() {
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("""{"hello":"world"}""") }
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("not json") }
    }
}
