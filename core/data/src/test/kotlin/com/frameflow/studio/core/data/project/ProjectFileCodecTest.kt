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
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ReverseSource
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.PhotoRetouch
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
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
    fun musicMediaMustBeAudio() {
        val doc = testDocument().copy(assets = listOf(testAudio("m1", uri = "ff-music:open-road")))
        assertEquals(doc, ProjectFileCodec.decode(ProjectFileCodec.encode(doc, exportedAtMillis = 9_000)))

        listOf(
            "built-in music that is a picture" to doc.copy(assets = listOf(testImage("m1").copy(uri = "ff-music:open-road"))),
            "built-in music whose id is a path" to doc.copy(assets = listOf(testAudio("m1", uri = "ff-music:../x"))),
            "built-in music with no id" to doc.copy(assets = listOf(testAudio("m1", uri = "ff-music:"))),
        ).forEach { (damage, document) ->
            assertFailsWith<InvalidProjectFileException>(damage) { ProjectFileCodec.decode(ProjectFileCodec.encode(document, exportedAtMillis = 9_000)) }
        }
    }

    @Test
    fun artUrisMustBeWellFormedImages() {
        val art = listOf(
            testImage("s1", uri = "ff-sticker:heart"),
            testImage("s2", uri = "ff-shape:star-ffffcc00-fill"),
            testImage("s3", uri = "ff-bg:snow-1080x1920"),
            testImage("s4", uri = "ff-frame:instant-1080x1920"),
        )
        val doc = testDocument().copy(assets = art)
        assertEquals(doc, ProjectFileCodec.decode(ProjectFileCodec.encode(doc, exportedAtMillis = 9_000)))

        listOf(
            "a sticker that is a sound" to doc.copy(assets = listOf(testAudio("s1", uri = "ff-sticker:heart"))),
            "a sticker whose id is a path" to doc.copy(assets = listOf(testImage("s1", uri = "ff-sticker:../heart"))),
            "a shape the app cannot draw" to doc.copy(assets = listOf(testImage("s1", uri = "ff-shape:blob-ffffffff-fill"))),
            "a card too small to draw" to doc.copy(assets = listOf(testImage("s1", uri = "ff-bg:sunset-8x8"))),
            "a frame with no size" to doc.copy(assets = listOf(testImage("s1", uri = "ff-frame:instant"))),
        ).forEach { (damage, document) ->
            assertFailsWith<InvalidProjectFileException>(damage) { ProjectFileCodec.decode(ProjectFileCodec.encode(document, exportedAtMillis = 9_000)) }
        }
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
    fun truncatedFrameflowFileIsDamaged() {
        val bytes = ProjectFileCodec.encode(testDocument(), exportedAtMillis = 9_000).encodeToByteArray()
        val firstHalf = bytes.copyOf(bytes.size / 2).decodeToString()

        val failure = assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode(firstHalf) }

        assertTrue(failure.damaged, "a FRAMEFLOW file cut short is a damaged project, not another kind of file")
    }

    @Test
    fun otherJsonIsNotAProject() {
        val failure = assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("""{"a":1}""") }

        assertFalse(failure.damaged)
    }

    @Test
    fun frameflowFileWithABadDocumentIsDamaged() {
        val text = ProjectFileCodec.encode(testDocument(), exportedAtMillis = 9_000)
        val badDocument = Regex("\"document\"\\s*:").replace(text, "\"document\":{\"is\":\"not a project\"},\"was\":")

        val failure = assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode(badDocument) }

        assertTrue(failure.damaged, "the file says it is a FRAMEFLOW project, so its document is damaged")
    }

    @Test
    fun decode_rejectsOtherFiles() {
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("""{"hello":"world"}""") }
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("not json") }
    }

    // Part B: placement, keyframes, effects, keys, masks, reversed copies and photo additions.

    private val moved = LayerPlacement(centerX = 0.3f, scale = 1.5f, rotationDegrees = 10f)

    /** A video project using every Part B field a video project has. */
    private fun partBVideo(): ProjectDocument {
        val ids = listOf("c1", "c2").iterator()
        val doc = testDocument().appendAssets(listOf(testVideo("v1"), testImage("i1")), 3_000_000, { ids.next() }, 2_000)
        val main = doc.timeline.mainTrack!!
        val video = main.clips[0].copy(
            assetId = "rv",
            placement = moved,
            keyframes = listOf(Keyframe(0, LayerPlacement()), Keyframe(1_000_000, moved, Easing.LINEAR)),
            effects = listOf(EffectChoice(EffectKind.VHS, 0.8f), EffectChoice(EffectKind.WAVE)),
            reversedFrom = ReverseSource("v1", 0, 5_000_000),
        )
        val overlay = Track(
            "o1",
            TrackKind.OVERLAY,
            listOf(
                Clip(
                    "ov1", "i1", startUs = 500_000, sourceStartUs = 0, sourceEndUs = 2_000_000,
                    placement = LayerPlacement(scale = 0.5f, opacity = 0.7f),
                    keyframes = listOf(Keyframe(0, LayerPlacement(scale = 0.5f)), Keyframe(1_500_000, LayerPlacement(centerX = 1f, scale = 0.5f))),
                    effects = listOf(EffectChoice(EffectKind.GLITCH, 1f)),
                    chromaKey = ChromaKey(strength = 0.6f),
                    mask = LayerMask(MaskShape.RECTANGLE, centerX = 0.375f, roundness = 0.3f, invert = true),
                ),
            ),
        )
        val title = TextClip("t1", 0, 2_000_000, "Hi", keyframes = listOf(Keyframe(0, LayerPlacement()), Keyframe(500_000, LayerPlacement(centerY = 0.2f))))
        val reversed = testVideo("rv", uri = "ff-project:reverse-v1-0-5000000.mp4")
        return doc.copy(
            assets = doc.assets + reversed + testAudio("s1"),
            timeline = Timeline(listOf(main.copy(clips = listOf(video, main.clips[1])), overlay, Track("x1", TrackKind.TEXT, texts = listOf(title)))),
        )
    }

    /** A photo project using every Part B field a photo project has. */
    private fun partBPhoto(): ProjectDocument = testDocument(type = ProjectType.PHOTO)
        .copy(assets = listOf(testImage("base"), testImage("logo")))
        .copy(
            photo = PhotoEdit(
                layers = listOf(ImageLayer(id = "L1", assetId = "logo")),
                texts = listOf(PhotoText("T1", "Hello", TextStyle(size = 0.1f), LayerPlacement(centerY = 0.8f, rotationDegrees = -15f))),
                border = PhotoBorder(0.1f, 0xFF112233.toInt()),
                effects = listOf(EffectChoice(EffectKind.FILM, 0.3f), EffectChoice(EffectKind.LIGHT_LEAK)),
                perspective = Perspective(-0.4f, 0.25f),
            ),
        )

    private fun roundTrip(document: ProjectDocument) = ProjectFileCodec.decode(ProjectFileCodec.encode(document, exportedAtMillis = 9_000))

    private fun assertRefused(document: ProjectDocument, damage: String = "") {
        assertFailsWith<InvalidProjectFileException>(damage) { roundTrip(document) }
    }

    private fun ProjectDocument.withMainClip(change: (Clip) -> Clip) = copy(
        timeline = Timeline(timeline.tracks.map { if (it.kind == TrackKind.MAIN) it.copy(clips = listOf(change(it.clips[0])) + it.clips.drop(1)) else it }),
    )

    private fun ProjectDocument.withOverlayClip(change: (Clip) -> Clip) = copy(
        timeline = Timeline(timeline.tracks.map { if (it.kind == TrackKind.OVERLAY) it.copy(clips = it.clips.map(change)) else it }),
    )

    private fun ProjectDocument.withTracks(vararg extra: Track) = copy(timeline = Timeline(timeline.tracks + extra))

    /** Every key Part B added, taken out of clips, titles and the photo, as a Part A file has it. */
    private fun JsonElement.withoutPartB(): JsonElement = when (this) {
        is JsonObject -> {
            val dropped = buildSet {
                add("keyframes")
                if ("sourceStartUs" in this@withoutPartB) addAll(listOf("placement", "effects", "chromaKey", "mask", "reversedFrom"))
            }
            JsonObject(
                filterKeys { it !in dropped }.mapValues { (key, value) ->
                    if (key == "photo") JsonObject((value as JsonObject).filterKeys { it !in setOf("texts", "border", "effects", "perspective") }).withoutPartB() else value.withoutPartB()
                },
            )
        }
        is JsonArray -> JsonArray(map { it.withoutPartB() })
        else -> this
    }

    @Test
    fun partADocumentsOpenWithDefaults() {
        val ids = listOf("c1", "c2").iterator()
        val partA = testDocument().appendAssets(listOf(testVideo("v1"), testImage("i1")), 3_000_000, { ids.next() }, 2_000)
            .withTracks(
                Track("o1", TrackKind.OVERLAY, listOf(Clip("ov1", "i1", 0, 0, 1_000_000))),
                Track("x1", TrackKind.TEXT, texts = listOf(TextClip("t1", 0, 2_000_000, "Hi", placement = LayerPlacement(centerY = 0.2f)))),
            )
        val written = Json.parseToJsonElement(ProjectFileCodec.encode(partA, exportedAtMillis = 9_000)).withoutPartB().toString()
        for (key in listOf("keyframes", "effects", "chromaKey", "mask", "reversedFrom", "border", "perspective")) {
            assertFalse("\"$key\"" in written, "$key is gone from the file")
        }

        val opened = ProjectFileCodec.decode(written)

        assertEquals(partA, opened)
        val clip = opened.timeline.mainTrack!!.clips[0]
        assertEquals(LayerPlacement(), clip.placement)
        assertTrue(clip.keyframes.isEmpty())
        assertTrue(opened.photo.texts.isEmpty())
        assertEquals(LayerPlacement(centerY = 0.2f), opened.timeline.texts.single().placement, "a title keeps its own placement")
    }

    @Test
    fun partBFieldsRoundTrip() {
        val video = partBVideo()
        val photo = partBPhoto()

        assertEquals(video, roundTrip(video))
        assertEquals(photo, roundTrip(photo))
    }

    @Test
    fun refusesFiftyOneKeyframes() {
        assertRefused(partBVideo().withMainClip { it.copy(keyframes = List(51) { i -> Keyframe(i * 10_000L, LayerPlacement()) }) })
    }

    @Test
    fun refusesUnsortedKeyframes() {
        assertRefused(partBVideo().withMainClip { it.copy(keyframes = it.keyframes.reversed()) })
        assertRefused(partBVideo().withOverlayClip { it.copy(keyframes = it.keyframes.reversed()) }, "on an overlay")
    }

    @Test
    fun refusesAClipPlacedOutOfRange() {
        assertRefused(partBVideo().withMainClip { it.copy(placement = LayerPlacement(scale = 20f)) })
    }

    @Test
    fun refusesFourEffects() {
        val four = listOf(EffectKind.BLUR, EffectKind.GLOW, EffectKind.VHS, EffectKind.FILM).map { EffectChoice(it) }
        assertRefused(partBVideo().withMainClip { it.copy(effects = four) })
    }

    @Test
    fun refusesOneEffectKindTwice() {
        assertRefused(partBVideo().withMainClip { it.copy(effects = listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.BLUR, 0.9f))) })
    }

    @Test
    fun refusesGlitchOnAPhoto() {
        val photo = partBPhoto()
        assertRefused(photo.copy(photo = photo.photo.copy(effects = listOf(EffectChoice(EffectKind.GLITCH)))))
    }

    @Test
    fun refusesAChromaKeyOnAMainClip() {
        assertRefused(partBVideo().withMainClip { it.copy(chromaKey = ChromaKey()) }, "a key on the main track")
        assertRefused(partBVideo().withMainClip { it.copy(mask = LayerMask(MaskShape.CIRCLE)) }, "a mask on the main track")
    }

    @Test
    fun refusesABrokenChromaKey() {
        assertRefused(partBVideo().withOverlayClip { it.copy(chromaKey = ChromaKey(strength = 2f)) })
    }

    @Test
    fun refusesANaNMask() {
        val text = ProjectFileCodec.encode(partBVideo(), exportedAtMillis = 9_000)
        val damaged = text.replace("\"centerX\":0.375", "\"centerX\":NaN")
        assertNotEquals(text, damaged)

        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode(damaged) }
    }

    @Test
    fun refusesAMaskOutOfRange() {
        assertRefused(partBVideo().withOverlayClip { it.copy(mask = LayerMask(MaskShape.CIRCLE, width = 3f)) })
    }

    @Test
    fun refusesAReverseSourceOfAMissingAsset() {
        assertRefused(partBVideo().withMainClip { it.copy(reversedFrom = ReverseSource("gone", 0, 5_000_000)) }, "a missing asset")
        assertRefused(partBVideo().withMainClip { it.copy(reversedFrom = ReverseSource("v1", 5_000_000, 1_000_000)) }, "a range that ends before it starts")
    }

    @Test
    fun refusesKeyframesOnASound() {
        val music = Clip("m1", "s1", 0, 0, 4_000_000)
        val document = partBVideo()
        assertRefused(document.withTracks(Track("a1", TrackKind.AUDIO, listOf(music.copy(keyframes = listOf(Keyframe(0, LayerPlacement())))))), "keyframes")
        assertRefused(document.withTracks(Track("a1", TrackKind.AUDIO, listOf(music.copy(effects = listOf(EffectChoice(EffectKind.BLUR)))))), "effects")
        assertRefused(document.withTracks(Track("a1", TrackKind.AUDIO, listOf(music.copy(placement = moved)))), "a placement")
        assertEquals(document.withTracks(Track("a1", TrackKind.AUDIO, listOf(music))), roundTrip(document.withTracks(Track("a1", TrackKind.AUDIO, listOf(music)))))
    }

    @Test
    fun refusesKeyframesOnACaptionCue() {
        val cue = TextClip("q1", 0, 1_000_000, "Hey", keyframes = listOf(Keyframe(0, LayerPlacement())))
        assertRefused(partBVideo().withTracks(Track("cc", TrackKind.CAPTIONS, texts = listOf(cue), captionStyle = CaptionStyle())))
    }

    @Test
    fun refusesTwentyOnePhotoTexts() {
        val photo = partBPhoto()
        assertRefused(photo.copy(photo = photo.photo.copy(texts = List(21) { PhotoText("T$it", "Hi") })))
    }

    @Test
    fun refusesAPhotoTextWithALayersId() {
        val photo = partBPhoto()
        assertRefused(photo.copy(photo = photo.photo.copy(texts = listOf(PhotoText("L1", "Hi")))), "a layer's id")
        assertRefused(photo.copy(photo = photo.photo.copy(texts = listOf(PhotoText("T1", "Hi"), PhotoText("T1", "Yo")))), "two texts with one id")
        assertRefused(photo.copy(photo = photo.photo.copy(texts = listOf(PhotoText("T1", " ")))), "a text with no words")
    }

    @Test
    fun refusesABorderOverTwentyPercent() {
        val photo = partBPhoto()
        assertRefused(photo.copy(photo = photo.photo.copy(border = PhotoBorder(0.25f))))
    }

    @Test
    fun refusesPerspectiveOutOfRange() {
        val photo = partBPhoto()
        assertRefused(photo.copy(photo = photo.photo.copy(perspective = Perspective(vertical = 1.5f))))
    }

    // Phase 6: the photo's cut-out and retouch.

    private fun ring(points: Int, centerX: Float, centerY: Float, radius: Float) = List(points) { i ->
        val angle = 2 * Math.PI * i / points
        FacePoint((centerX + radius * Math.cos(angle)).toFloat(), (centerY + radius * Math.sin(angle)).toFloat())
    }

    private fun testFace(ovalPoints: Int = 36) = FaceShape(
        oval = ring(ovalPoints, 0.5f, 0.45f, 0.2f),
        leftEye = ring(16, 0.42f, 0.4f, 0.03f),
        rightEye = ring(16, 0.58f, 0.4f, 0.03f),
        leftBrow = ring(10, 0.42f, 0.34f, 0.04f),
        rightBrow = ring(10, 0.58f, 0.34f, 0.04f),
        outerLips = ring(20, 0.5f, 0.56f, 0.06f),
        innerMouth = ring(18, 0.5f, 0.56f, 0.03f),
    )

    private fun cutoutPhoto(background: CutoutBackground = CutoutBackground.None): ProjectDocument {
        val document = partBPhoto()
        return document.copy(
            photo = document.photo.copy(
                cutout = PhotoCutout(OwnedMedia.projectUri("cutout-m1.png"), background, feather = 0.4f, edge = -0.2f),
                retouch = PhotoRetouch(listOf(testFace()), smooth = 0.7f, even = 0.2f, eyes = 0.1f, teeth = 0.5f),
            ),
        )
    }

    private fun ProjectDocument.withCutout(change: (PhotoCutout) -> PhotoCutout) = copy(photo = photo.copy(cutout = change(photo.cutout!!)))

    private fun ProjectDocument.withRetouch(change: (PhotoRetouch) -> PhotoRetouch) = copy(photo = photo.copy(retouch = change(photo.retouch!!)))

    @Test
    fun cutoutAndRetouchRoundTrip() {
        for (background in listOf(CutoutBackground.None, CutoutBackground.Colour(0xFFF3EBDD), CutoutBackground.Blur(0.8f), CutoutBackground.Photo("logo"))) {
            val document = cutoutPhoto(background)
            assertEquals(document, roundTrip(document), "$background")
        }
    }

    @Test
    fun olderPhotoProjectsOpenWithoutCutoutOrRetouch() {
        val written = Json.parseToJsonElement(ProjectFileCodec.encode(cutoutPhoto(), exportedAtMillis = 9_000)) as JsonObject
        val document = written["document"] as JsonObject
        val photo = document["photo"] as JsonObject
        val olderPhoto = JsonObject(photo.filterKeys { it != "cutout" && it != "retouch" })
        val older = JsonObject(written + ("document" to JsonObject(document + ("photo" to olderPhoto)))).toString()
        assertFalse("cutout" in older)

        val opened = ProjectFileCodec.decode(older)

        assertNull(opened.photo.cutout)
        assertNull(opened.photo.retouch)
        assertEquals(partBPhoto(), opened)
    }

    @Test
    fun badCutoutsOrRetouchAreRefused() {
        val document = cutoutPhoto()
        assertRefused(document.withCutout { it.copy(maskUri = OwnedMedia.projectUri("rec-1.m4a")) }, "a mask that is not a cut-out")
        assertRefused(document.withCutout { it.copy(maskUri = "content://media/external/images/media/9") }, "a mask outside the project")
        assertRefused(document.withCutout { it.copy(feather = 1.5f) }, "feather 1.5")
        assertRefused(document.withCutout { it.copy(background = CutoutBackground.Photo("missing")) }, "a background photo that is not there")
        assertRefused(document.withCutout { it.copy(background = CutoutBackground.Colour(0x00FFFFFF)) }, "a see-through colour")
        assertRefused(document.withRetouch { it.copy(faces = listOf(testFace(ovalPoints = 65))) }, "a 65-point polygon")
        assertRefused(document.withRetouch { it.copy(smooth = -0.1f) }, "a strength of -0.1")
        assertRefused(document.withRetouch { it.copy(faces = List(11) { testFace() }) }, "eleven faces")
    }
}
