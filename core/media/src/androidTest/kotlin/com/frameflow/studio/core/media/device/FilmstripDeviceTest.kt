package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.thumbnail.FrameReaders
import com.frameflow.studio.core.media.thumbnail.MediaBitmaps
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

/**
 * A filmstrip of twenty frames of one 10 s clip, read through the shared [FrameReaders] (one open
 * reader) and, for comparison, the way it was read before (a reader opened for every frame).
 */
@RunWith(AndroidJUnit4::class)
class FilmstripDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun stop() = scope.cancel()

    @Test
    fun twentyFramesOfOneClip() {
        val asset = TestMedia.longTextureVideo(context)
        val readers = FrameReaders(context, scope)
        val times = List(FRAMES) { it * STEP_US }

        val pooledStart = SystemClock.elapsedRealtime()
        val pooled = runBlocking {
            times.map { atUs -> readers.use(asset.uri) { MediaBitmaps.videoFrameCovering(it, atUs, WIDTH_PX, HEIGHT_PX) } }
        }
        val pooledMs = SystemClock.elapsedRealtime() - pooledStart

        val eachStart = SystemClock.elapsedRealtime()
        val each = times.map { atUs -> MediaBitmaps.videoFrameCovering(context, asset.uri.toUri(), atUs, WIDTH_PX, HEIGHT_PX) }
        val eachMs = SystemClock.elapsedRealtime() - eachStart

        Log.w("FfDiag", "filmstrip $FRAMES frames: $pooledMs ms (one reader)")
        Log.w("FfDiag", "filmstrip $FRAMES frames: $eachMs ms (a reader per frame)")
        assertFrames("one reader", pooled)
        assertFrames("a reader per frame", each)
    }

    private fun assertFrames(how: String, frames: List<Bitmap?>) {
        assertEquals(FRAMES, frames.size)
        frames.forEachIndexed { index, frame ->
            assertTrue("$how: frame $index at ${index * STEP_US} µs", frame != null && frame.width > 0 && frame.height > 0)
        }
    }

    private companion object {
        const val FRAMES = 20
        const val STEP_US = 500_000L
        const val WIDTH_PX = 96
        const val HEIGHT_PX = 170
    }
}
