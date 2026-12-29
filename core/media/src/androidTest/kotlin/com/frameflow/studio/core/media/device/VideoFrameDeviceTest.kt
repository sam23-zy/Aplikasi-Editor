package com.frameflow.studio.core.media.device

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.BitmapImage
import coil3.decode.DataSource
import coil3.fetch.ImageFetchResult
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.media.thumbnail.FrameReaders
import com.frameflow.studio.core.media.thumbnail.VideoFrameFetcher
import com.frameflow.studio.core.media.thumbnail.VideoFrameRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The filmstrip's frames, read from real media. */
@RunWith(AndroidJUnit4::class)
class VideoFrameDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun stop() = scope.cancel()

    @Test
    fun frameIsUprightAndScaled() {
        val asset = TestMedia.twoColourVideo(context)
        val request = VideoFrameRequest(asset.uri, timeUs = 500_000, widthPx = 96, heightPx = 54)

        val result = runBlocking { VideoFrameFetcher(FrameReaders(context, scope), request).fetch() } as ImageFetchResult
        val frame = (result.image as BitmapImage).bitmap

        assertTrue("frame was ${frame.width}×${frame.height}", frame.width <= 96 && frame.height >= 54)
        assertEquals("red", frame.colourAt(0.25f, 0.5f))
        assertEquals("blue", frame.colourAt(0.75f, 0.5f))
        assertEquals(DataSource.DISK, result.dataSource)
    }
}
