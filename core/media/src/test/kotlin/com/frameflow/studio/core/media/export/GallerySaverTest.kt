package com.frameflow.studio.core.media.export

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaScannerConnection

/** Android 8 and 9, which have no MediaStore folders of their own: the file is copied into the public folder. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [28])
class GallerySaverTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val saver = GallerySaver(context).apply { scanTimeoutMillis = 50 }
    private val movies get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "FRAMEFLOW")
    private val pictures get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "FRAMEFLOW")

    @After
    fun reset() {
        ShadowMediaScannerConnection.reset()
        movies.deleteRecursively()
        pictures.deleteRecursively()
    }

    private fun render(name: String, bytes: Int = 100_000) =
        File(context.cacheDir, name).apply { writeBytes(ByteArray(bytes) { (it % 251).toByte() }) }

    @Test
    fun aVideoIsCopiedIntoMoviesFRAMEFLOW_underAFreeName_andScanned() = runBlocking {
        val source = render("render.mp4")

        val first = saver.save(source, "Trip.mp4", "video/mp4", SavedKind.VIDEO)
        val second = saver.save(source, "Trip.mp4", "video/mp4", SavedKind.VIDEO)

        assertEquals(listOf("Trip (1).mp4", "Trip.mp4"), movies.list()!!.sorted())
        assertContentEquals(source.readBytes(), File(movies, "Trip.mp4").readBytes())
        assertTrue(File(movies, "Trip.mp4").path in ShadowMediaScannerConnection.getSavedPaths())
        assertEquals("content", first.scheme)
        assertNotEquals(first, second)
        assertTrue(source.exists(), "the render is the caller's to delete")
    }

    @Test
    fun whenTheScannerDoesNotAnswer_theFileIsAddedToTheGalleryByItsPath() = runBlocking {
        val saved = saver.save(render("render.jpg", 10), "Cover.jpg", "image/jpeg", SavedKind.PHOTO)

        val insert = shadowOf(context.contentResolver).insertStatements.single()
        assertEquals(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, insert.uri)
        assertEquals(File(pictures, "Cover.jpg").path, insert.contentValues.getAsString(MediaStore.MediaColumns.DATA))
        assertEquals("image/jpeg", insert.contentValues.getAsString(MediaStore.MediaColumns.MIME_TYPE))
        assertTrue(saved.toString().startsWith(MediaStore.Images.Media.EXTERNAL_CONTENT_URI.toString()))
    }

    @Test
    fun aRenderThatCannotBeReadLeavesNothingBehind() {
        assertFailsWith<ExportFailure> {
            runBlocking { saver.save(File(context.cacheDir, "gone.mp4"), "Trip.mp4", "video/mp4", SavedKind.VIDEO) }
        }

        assertEquals(emptyList(), movies.list().orEmpty().toList())
    }

    @Test
    fun foldersAreNamedAsTheGalleryShowsThem() {
        assertEquals("Movies/FRAMEFLOW", saver.folderName(SavedKind.VIDEO))
        assertEquals("Pictures/FRAMEFLOW", saver.folderName(SavedKind.PHOTO))
    }
}
