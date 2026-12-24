package com.frameflow.studio.core.media.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaMetadataRetriever

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RetrieverFrameStillsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var directories: MediaDirectories
    private lateinit var stills: RetrieverFrameStills
    private val uri = Uri.parse("content://media/external/video/media/7")
    private val video = MediaAsset(id = "v1", uri = uri.toString(), kind = MediaKind.VIDEO, displayName = "clip.mp4", durationUs = 5_000_000, width = 64, height = 48)
    private val clock = object : Clock {
        override fun nowMillis(): Long = 42
    }

    @Before
    fun setUp() {
        val root = folder.newFolder()
        directories = MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"))
        stills = RetrieverFrameStills(context, MediaLocator(directories), clock, Dispatchers.Unconfined)
    }

    @Test
    fun stillIsThePngOfTheFrameInTheProjectsMedia() = runTest {
        ShadowMediaMetadataRetriever.addFrame(context, uri, 1_000_000, Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) })

        val still = stills.still("p1", video, 1_000_000, "a1")

        assertEquals("ff-project:freeze-a1.png", still.uri)
        assertEquals(listOf<Any>("a1", MediaKind.IMAGE, "image/png", 64, 48, 0, 42L), listOf(still.id, still.kind, still.mimeType!!, still.width, still.height, still.rotationDegrees, still.importedAtMillis))
        val file = File(mediaDir(), "freeze-a1.png")
        assertEquals(file.length(), still.sizeBytes)
        val png = BitmapFactory.decodeFile(file.path)
        assertEquals(Color.RED, png.getPixel(10, 10))
        assertEquals(listOf("freeze-a1.png"), mediaDir().list()!!.toList())
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.P])
    fun androidNineTakesTheFrameWithTheCallItHas() = runTest {
        // Android 9 has BitmapParams, but not getFrameAtTime with them.
        ShadowMediaMetadataRetriever.addFrame(context, uri, 1_000_000, Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) })

        val still = stills.still("p1", video, 1_000_000, "a4")

        val png = BitmapFactory.decodeFile(File(mediaDir(), "freeze-a4.png").path)
        assertEquals(Color.BLUE, png.getPixel(10, 10))
        assertEquals(64 to 48, still.width to still.height)
    }

    @Test
    fun unreadableFrameSaysSoAndLeavesNoFile() = runTest {
        val reason = reasonOf { stills.still("p1", video, 2_500_000, "a2") }

        assertEquals(FreezeException.Reason.SOURCE_UNREADABLE, reason)
        assertTrue(mediaDir().list().isNullOrEmpty())
    }

    @Test
    fun failedWriteSaysSoAndLeavesNoPart() = runTest {
        ShadowMediaMetadataRetriever.addFrame(context, uri, 1_000_000, Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888))
        // A file where the PNG's part file would go: it cannot be opened for writing.
        mediaDir().mkdirs()
        File(mediaDir(), "freeze-a3.png.part").mkdirs()

        val reason = reasonOf { stills.still("p1", video, 1_000_000, "a3") }

        assertEquals(FreezeException.Reason.WRITE_FAILED, reason)
        assertTrue(File(mediaDir(), "freeze-a3.png").exists().not())
    }

    private fun mediaDir() = File(File(directories.projects, "p1"), "media")

    private suspend fun reasonOf(block: suspend () -> Unit): FreezeException.Reason {
        try {
            block()
        } catch (e: FreezeException) {
            return e.reason
        }
        fail("no FreezeException")
        error("unreachable")
    }
}
