package com.frameflow.studio.core.media.store

import android.database.MatrixCursor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioCursorMappingTest {

    @Test
    fun rowMapsToDeviceAudio() {
        val cursor = cursorOf(row(id = 7, title = "Night Drive", artist = "Kaito", name = "night_drive.mp3"))

        assertEquals(
            DeviceAudio(
                uri = "content://media/external/audio/media/7",
                title = "Night Drive",
                artist = "Kaito",
                durationMs = 185_000,
                sizeBytes = 4_000_000,
                mimeType = "audio/mpeg",
            ),
            AudioCursorMapping.readAll(cursor).single(),
        )
    }

    @Test
    fun unknownArtistIsNone() {
        val cursor = cursorOf(
            row(id = 1, artist = MediaStore.UNKNOWN_STRING),
            row(id = 2, artist = " "),
            row(id = 3, artist = null),
        )

        AudioCursorMapping.readAll(cursor).forEach { assertNull(it.artist) }
    }

    @Test
    fun missingTitleUsesTheFileName() {
        val cursor = cursorOf(
            row(id = 1, title = null, name = "voice note 3.m4a"),
            row(id = 2, title = "  ", name = "beat"),
        )

        assertEquals(listOf("voice note 3", "beat"), AudioCursorMapping.readAll(cursor).map { it.title })
    }

    @Test
    fun rowsWithoutALengthAreSkipped() {
        val cursor = cursorOf(
            row(id = 1, durationMs = null),
            row(id = 2, durationMs = 0),
            row(id = 3, durationMs = 1_000),
        )

        assertEquals(listOf("content://media/external/audio/media/3"), AudioCursorMapping.readAll(cursor).map { it.uri })
    }

    private fun cursorOf(vararg rows: Map<String, Any?>): MatrixCursor {
        val cursor = MatrixCursor(AudioCursorMapping.PROJECTION)
        rows.forEach { values ->
            val builder = cursor.newRow()
            values.forEach { (column, value) -> builder.add(column, value) }
        }
        return cursor
    }

    private fun row(
        id: Long,
        title: String? = "Song",
        artist: String? = "Artist",
        name: String = "song.mp3",
        durationMs: Long? = 185_000,
    ): Map<String, Any?> = mapOf(
        MediaStore.Audio.Media._ID to id,
        MediaStore.Audio.Media.TITLE to title,
        MediaStore.Audio.Media.ARTIST to artist,
        MediaStore.Audio.Media.DISPLAY_NAME to name,
        MediaStore.Audio.Media.DURATION to durationMs,
        MediaStore.Audio.Media.SIZE to 4_000_000L,
        MediaStore.Audio.Media.MIME_TYPE to "audio/mpeg",
    )
}
