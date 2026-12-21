package com.frameflow.studio.core.media.store

import android.database.MatrixCursor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CursorMappingTest {

    @Test
    fun videoRowWithRotationMapsToRotatedVideo() {
        val cursor = cursorOf(
            row(id = 42, mediaType = VIDEO, name = "clip.mp4", mime = "video/mp4", durationMs = 12_345, orientation = 90),
        )

        val media = CursorMapping.readAll(cursor).single()

        assertEquals(
            DeviceMedia(
                id = 42,
                uri = "content://media/external/video/media/42",
                kind = MediaKind.VIDEO,
                displayName = "clip.mp4",
                mimeType = "video/mp4",
                durationMs = 12_345,
                width = 1920,
                height = 1080,
                orientation = 90,
                sizeBytes = 2_048,
                dateTakenMillis = 1_700_000_000_000,
                bucketId = "7",
                bucketName = "Camera",
            ),
            media,
        )
    }

    @Test
    fun imageRowUsesImageUriAndHasNoDuration() {
        val cursor = cursorOf(row(id = 5, mediaType = IMAGE, name = "a.jpg", mime = "image/jpeg", durationMs = null))

        val media = CursorMapping.readAll(cursor).single()

        assertEquals(MediaKind.IMAGE, media.kind)
        assertEquals("content://media/external/images/media/5", media.uri)
        assertEquals(0L, media.durationMs)
    }

    @Test
    fun rowWithoutBucketNameKeepsTheNameEmptyForTheUiToLabel() {
        val cursor = cursorOf(row(id = 1, mediaType = IMAGE, name = "a.jpg", mime = "image/jpeg", bucketName = null))

        val media = CursorMapping.readAll(cursor).single()

        assertNull(media.bucketName)
        assertEquals("7", media.bucketId)
    }

    @Test
    fun rowWithoutDateTakenFallsBackToTheModifiedDate() {
        val cursor = cursorOf(
            row(id = 1, mediaType = IMAGE, name = "a.jpg", mime = "image/jpeg", dateTaken = null, dateModifiedSeconds = 1_600_000_000),
        )

        assertEquals(1_600_000_000_000, CursorMapping.readAll(cursor).single().dateTakenMillis)
    }

    @Test
    fun rowsThatAreNeitherPhotoNorVideoAreSkipped() {
        val cursor = cursorOf(
            row(id = 1, mediaType = AUDIO, name = "song.mp3", mime = "audio/mpeg"),
            row(id = 2, mediaType = IMAGE, name = "a.jpg", mime = "image/jpeg"),
        )

        assertEquals(listOf(2L), CursorMapping.readAll(cursor).map { it.id })
    }

    @Test
    fun rowWithUnknownMediaTypeFallsBackToItsMimeType() {
        val cursor = cursorOf(row(id = 3, mediaType = NONE, name = "b.mp4", mime = "video/mp4"))

        assertEquals(MediaKind.VIDEO, CursorMapping.readAll(cursor).single().kind)
    }

    private fun cursorOf(vararg rows: Map<String, Any?>): MatrixCursor {
        val cursor = MatrixCursor(CursorMapping.PROJECTION)
        rows.forEach { values ->
            val builder = cursor.newRow()
            values.forEach { (column, value) -> builder.add(column, value) }
        }
        return cursor
    }

    private fun row(
        id: Long,
        mediaType: Int,
        name: String,
        mime: String,
        durationMs: Long? = 0,
        orientation: Int? = 0,
        bucketName: String? = "Camera",
        dateTaken: Long? = 1_700_000_000_000,
        dateModifiedSeconds: Long = 1_650_000_000,
    ): Map<String, Any?> = mapOf(
        MediaStore.Files.FileColumns._ID to id,
        MediaStore.Files.FileColumns.MEDIA_TYPE to mediaType,
        MediaStore.MediaColumns.DISPLAY_NAME to name,
        MediaStore.MediaColumns.MIME_TYPE to mime,
        MediaStore.Video.VideoColumns.DURATION to durationMs,
        MediaStore.MediaColumns.WIDTH to 1920,
        MediaStore.MediaColumns.HEIGHT to 1080,
        MediaStore.Images.ImageColumns.ORIENTATION to orientation,
        MediaStore.MediaColumns.SIZE to 2_048L,
        MediaStore.Images.ImageColumns.DATE_TAKEN to dateTaken,
        MediaStore.MediaColumns.DATE_MODIFIED to dateModifiedSeconds,
        MediaStore.Images.ImageColumns.BUCKET_ID to "7",
        MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME to bucketName,
    )

    private companion object {
        const val NONE = MediaStore.Files.FileColumns.MEDIA_TYPE_NONE
        const val IMAGE = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        const val AUDIO = MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
        const val VIDEO = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
    }
}
