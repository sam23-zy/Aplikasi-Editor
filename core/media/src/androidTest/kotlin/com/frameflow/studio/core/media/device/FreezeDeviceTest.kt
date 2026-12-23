package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.media.edit.RetrieverFrameStills
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Freezes frames of real videos with the app's engine and reads back the stills it saves. */
@RunWith(AndroidJUnit4::class)
class FreezeDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val directories = DeviceMedia.directories(context)
    private val stills = RetrieverFrameStills(context, MediaLocator(directories), Clock.System, Dispatchers.IO)

    @Test
    fun stillIsTheFrameAtTheSourceTime() {
        val steps = TestMedia.stepsVideo(context)

        assertEquals("blue", pictureOf(still(steps, 1_250_000, "f1")).colourAt(0.5f, 0.5f))
        assertEquals("red", pictureOf(still(steps, 250_000, "f2")).colourAt(0.5f, 0.5f))
    }

    @Test
    fun stillIsFullSize() {
        val still = still(TestMedia.stepsVideo(context), 250_000, "f3")

        assertEquals(TestMedia.WIDTH to TestMedia.HEIGHT, still.width to still.height)
        val picture = pictureOf(still)
        assertEquals(TestMedia.WIDTH to TestMedia.HEIGHT, picture.width to picture.height)
    }

    @Test
    fun sidewaysVideoGivesAnUprightStill() {
        val sideways = TestMedia.sideways(context, TestMedia.twoColourVideo(context))
        check(sideways.rotationDegrees == 90) { "The sideways video came out as $sideways" }

        val still = still(sideways, 500_000, "f4")

        assertEquals(Triple(TestMedia.HEIGHT, TestMedia.WIDTH, 0), Triple(still.width, still.height, still.rotationDegrees))
        // Turned a quarter clockwise, the red left half is on top.
        val picture = pictureOf(still)
        assertEquals(TestMedia.HEIGHT to TestMedia.WIDTH, picture.width to picture.height)
        assertEquals("red", picture.colourAt(0.5f, 0.25f))
        assertEquals("blue", picture.colourAt(0.5f, 0.75f))
    }

    @Test
    fun stillIsSavedInTheProjectsMedia() {
        val still = still(TestMedia.stepsVideo(context), 750_000, "f5")

        assertEquals("ff-project:freeze-f5.png", still.uri)
        assertEquals(MediaKind.IMAGE, still.kind)
        assertTrue(File(mediaDir(), "freeze-f5.png").isFile)
        assertTrue(mediaDir().list().orEmpty().none { it.endsWith(".part") })
    }

    private fun still(asset: MediaAsset, sourceUs: Long, id: String): MediaAsset = runBlocking { stills.still(PROJECT, asset, sourceUs, id) }

    private fun pictureOf(still: MediaAsset): Bitmap =
        checkNotNull(BitmapFactory.decodeFile(File(mediaDir(), checkNotNull(OwnedMedia.projectFileName(still.uri))).path))

    private fun mediaDir() = File(File(directories.projects, PROJECT), "media")

    private companion object {
        const val PROJECT = "freeze-device-test"
    }
}
