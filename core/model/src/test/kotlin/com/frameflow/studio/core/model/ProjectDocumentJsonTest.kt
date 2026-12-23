package com.frameflow.studio.core.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ProjectDocumentJsonTest {
    @Test
    fun roundTrip() {
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 5_000_000, rotation = 90), image("i1")),
            photoDurationUs = 3_000_000,
            newId = SequentialIds()::newId,
            nowMillis = 2_000,
        ).withEditorState(EditorState(playheadUs = 1_234, selectedClipId = "id1"))

        assertEquals(doc, ProjectJson.decode(ProjectJson.encode(doc)))
    }

    @Test
    fun unknownFieldsFromNewerVersionsAreIgnored() {
        val text = ProjectJson.encode(emptyDocument())
            .replaceFirst("{", "{\"futureField\":{\"x\":1},")

        assertEquals(emptyDocument(), ProjectJson.decode(text))
    }

    @Test
    fun phase2DocumentsDecodeWithIdentityColour() {
        val doc = emptyDocument().appendAssets(listOf(video("v1", 5_000_000)), 3_000_000, SequentialIds()::newId, 2_000)
        val element = ProjectJson.format.parseToJsonElement(ProjectJson.encode(doc)).jsonObject
        val withoutColour = JsonObject(element - "photo").let { root ->
            val timeline = root.getValue("timeline").jsonObject
            val tracks = timeline.getValue("tracks").jsonArray.map { track ->
                val clips = track.jsonObject.getValue("clips").jsonArray.map { JsonObject(it.jsonObject - "grade") }
                JsonObject(track.jsonObject + ("clips" to JsonArray(clips)))
            }
            JsonObject(root + ("timeline" to JsonObject(timeline + ("tracks" to JsonArray(tracks)))))
        }
        assertFalse("grade" in withoutColour.toString())

        val decoded = ProjectJson.decode(withoutColour.toString())

        assertEquals(PhotoEdit(), decoded.photo)
        assertEquals(ColorGrade(), decoded.timeline.clips.single().grade)
        assertEquals(doc, decoded)
    }

    @Test
    fun gradedDocumentRoundTrips() {
        val grade = ColorGrade(
            adjustments = Adjustments(exposure = 0.25f, sharpness = 0.5f, vignette = -0.3f),
            hsl = mapOf(HslBand.AQUA to HslShift(hue = 0.1f, saturation = -0.2f, luminance = 0.3f)),
            curves = ToneCurves(master = listOf(CurvePoint(0f, 0.05f), CurvePoint(0.5f, 0.6f), CurvePoint(1f, 0.95f))),
            filter = FilterChoice.lut("abc", intensity = 0.7f),
        )
        val photo = emptyDocument(ProjectType.PHOTO).copy(assets = listOf(image("base")))
            .addImageLayers(listOf(image("logo")), SequentialIds("L")::newId, 3_000)
            .setPhotoGrade(grade, 3_000)
            .setPhotoTransform(ClipTransform(rotationDegrees = 90, crop = CropRect(0f, 0f, 0.5f, 0.5f)), 3_000)
        val doc = photo.updateImageLayer(photo.photo.layers.single().copy(opacity = 0.5f, rotationDegrees = -30f), 3_000)

        assertEquals(doc, ProjectJson.decode(ProjectJson.encode(doc)))
    }

    @Test
    fun phase3DocumentsDecodeWithoutTheNewFields() {
        val doc = emptyDocument().appendAssets(listOf(video("v1", 5_000_000), video("v2", 5_000_000)), 3_000_000, SequentialIds()::newId, 2_000)
        val element = ProjectJson.format.parseToJsonElement(ProjectJson.encode(doc)).jsonObject
        val phase3 = element.let { root ->
            val timeline = root.getValue("timeline").jsonObject
            val tracks = timeline.getValue("tracks").jsonArray.map { track ->
                val clips = track.jsonObject.getValue("clips").jsonArray.map {
                    JsonObject(it.jsonObject - "fadeInUs" - "fadeOutUs" - "transitionIn" - PART_B_CLIP_KEYS)
                }
                JsonObject(track.jsonObject - "texts" - "captionStyle" + ("clips" to JsonArray(clips)))
            }
            // A Phase 3 file has none of Part B's photo keys either.
            val photo = JsonObject(root.getValue("photo").jsonObject - PART_B_PHOTO_KEYS)
            JsonObject(root + ("timeline" to JsonObject(timeline + ("tracks" to JsonArray(tracks)))) + ("photo" to photo))
        }.toString()
        assertFalse("fadeInUs" in phase3 || "texts" in phase3 || "transitionIn" in phase3)

        assertEquals(doc, ProjectJson.decode(phase3))
    }

    @Test
    fun multitrackDocumentRoundTrips() {
        val base = emptyDocument().appendAssets(listOf(video("v1", 5_000_000, hasAudio = true), video("v2", 5_000_000)), 3_000_000, SequentialIds("c")::newId, 2_000)
        val main = base.timeline.mainTrack!!.let { track ->
            track.copy(clips = track.clips.map { if (it.id == "c2") it.copy(transitionIn = Transition(TransitionKind.PUSH_UP, 700_000)) else it }).packed()
        }
        val song = audio("s1", 60_000_000)
        val music = Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 1_000_000, 0, 8_000_000, volume = 0.6f, fadeInUs = 1_000_000, fadeOutUs = 2_000_000)))
        val title = TextClip(
            "t1", 500_000, 3_000_000, "Day one\nBali",
            style = TextStyle(fontId = TextStyle.font("f1"), size = 0.1f, colorArgb = 0xFFFFCC00.toInt(), italic = true, align = TextAlignment.START, outlineWidth = 0.1f, backgroundArgb = 0x80000000.toInt()),
            placement = LayerPlacement(centerX = 0.3f, centerY = 0.2f, scale = 1.5f, rotationDegrees = -10f, opacity = 0.9f),
            animation = TextAnimation(enter = TextEnter.TYPEWRITER, enterUs = 1_000_000, exit = TextExit.ZOOM, loop = TextLoop.WIGGLE),
        )
        val text = Track("x1", TrackKind.TEXT, texts = listOf(title), hidden = true)
        val captions = Track("cc", TrackKind.CAPTIONS, texts = listOf(TextClip("q1", 0, 2_000_000, "Hello")), captionStyle = CaptionStyle(position = CaptionPosition.TOP))
        val doc = base.copy(assets = base.assets + song, timeline = Timeline(listOf(main, text, captions, music)))

        assertEquals(doc, ProjectJson.decode(ProjectJson.encode(doc)))
    }

    private companion object {
        val PART_B_CLIP_KEYS = setOf("placement", "keyframes", "effects", "chromaKey", "mask", "reversedFrom")
        val PART_B_PHOTO_KEYS = setOf("texts", "border", "effects", "perspective")
    }
}
