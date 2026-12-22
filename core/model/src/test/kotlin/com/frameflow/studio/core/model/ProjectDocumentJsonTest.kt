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
}
