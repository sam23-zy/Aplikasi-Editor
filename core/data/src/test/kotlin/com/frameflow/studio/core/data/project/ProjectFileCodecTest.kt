package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.data.testDocument
import com.frameflow.studio.core.data.testImage
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.appendAssets
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        )

        for ((damage, document) in damaged) {
            assertFailsWith<InvalidProjectFileException>(damage) {
                ProjectFileCodec.decode(ProjectFileCodec.encode(document, exportedAtMillis = 9_000))
            }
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
    fun decode_rejectsOtherFiles() {
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("""{"hello":"world"}""") }
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("not json") }
    }
}
