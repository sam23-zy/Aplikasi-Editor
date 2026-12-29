package com.frameflow.studio.core.media.store

import com.frameflow.studio.core.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumGroupingTest {

    private val newestCamera = media(id = 1, date = 300, bucketId = "cam", bucketName = "Camera", kind = MediaKind.VIDEO)
    private val download = media(id = 2, date = 200, bucketId = "dl", bucketName = "Download")
    private val olderCamera = media(id = 3, date = 100, bucketId = "cam", bucketName = "Camera")
    private val rootFile = media(id = 4, date = 50, bucketId = null, bucketName = null)

    @Test
    fun allMediaComesFirstThenAlbumsByTheirNewestItem() {
        val albums = AlbumGrouping.group(listOf(newestCamera, download, olderCamera, rootFile))

        assertEquals(listOf(null, "cam", "dl"), albums.map { it.id })
        val all = albums[0]
        assertNull(all.name)
        assertEquals(4, all.count)
        assertEquals(newestCamera.uri, all.coverUri)
        assertEquals(MediaKind.VIDEO, all.coverKind)
        val camera = albums[1]
        assertEquals("Camera", camera.name)
        assertEquals(2, camera.count)
        assertEquals(newestCamera.uri, camera.coverUri)
        assertEquals(1, albums[2].count)
    }

    @Test
    fun albumCarriesItsCoversRotation() {
        val turnedPhoto = media(id = 5, date = 400, bucketId = "cam", bucketName = "Camera", orientation = 90)
        val olderTurned = media(id = 6, date = 10, bucketId = "dl", bucketName = "Download", orientation = 270)

        val albums = AlbumGrouping.group(listOf(turnedPhoto, newestCamera, download, olderTurned))

        assertEquals("All media shows the newest item, turned as it is", 90, albums[0].coverRotationDegrees)
        assertEquals("Camera's cover is its newest item", 90, albums[1].coverRotationDegrees)
        assertEquals("Download's cover is its newest item, not the turned older one", 0, albums[2].coverRotationDegrees)
    }

    @Test
    fun noMediaGivesNoAlbums() {
        assertTrue(AlbumGrouping.group(emptyList()).isEmpty())
    }

    @Test
    fun mediaIsOrderedNewestFirstThenByHighestId() {
        val sameDateNewerId = media(id = 9, date = 200)

        val ordered = listOf(olderCamera, download, sameDateNewerId, newestCamera).newestFirst()

        assertEquals(listOf(1L, 9L, 2L, 3L), ordered.map { it.id })
    }

    private fun media(
        id: Long,
        date: Long,
        bucketId: String? = "b",
        bucketName: String? = "B",
        kind: MediaKind = MediaKind.IMAGE,
        orientation: Int = 0,
    ) = DeviceMedia(
        id = id,
        uri = "content://media/external/images/media/$id",
        kind = kind,
        displayName = "$id.jpg",
        mimeType = "image/jpeg",
        durationMs = 0,
        width = 100,
        height = 100,
        orientation = orientation,
        sizeBytes = 10,
        dateTakenMillis = date,
        bucketId = bucketId,
        bucketName = bucketName,
    )
}
