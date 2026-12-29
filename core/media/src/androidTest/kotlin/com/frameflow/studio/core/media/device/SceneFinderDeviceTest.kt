package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.analysis.RetrieverSceneFinder
import com.frameflow.studio.core.media.files.MediaLocator
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Scene cuts found frame by frame in real videos by the phone's decoders. */
@RunWith(AndroidJUnit4::class)
class SceneFinderDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val finder = RetrieverSceneFinder(FrameSampler(context), MediaLocator(DeviceMedia.directories(context)), Dispatchers.IO)

    @Test
    fun stepsVideoCutsWithinOneFrame() {
        val steps = TestMedia.stepsVideo(context)
        val progress = mutableListOf<Float>()

        val cuts = runBlocking { finder.find(steps, PROJECT, 0, steps.durationUs) { synchronized(progress) { progress += it } } }

        assertEquals(cuts.toString(), 3, cuts.size)
        listOf(500_000L, 1_000_000L, 1_500_000L).zip(cuts).forEach { (expected, found) ->
            assertTrue("$cuts", abs(expected - found) <= ONE_FRAME_US)
        }
        assertEquals(1f, progress.last(), 1e-6f)
        assertEquals(progress.sorted(), progress)
    }

    @Test
    fun theRangeLimitsTheCuts() {
        val steps = TestMedia.stepsVideo(context)

        val cuts = runBlocking { finder.find(steps, PROJECT, 600_000, 1_400_000) {} }

        assertEquals(cuts.toString(), 1, cuts.size)
        assertTrue("$cuts", abs(cuts.single() - 1_000_000) <= ONE_FRAME_US)
    }

    /** Ten seconds searched for cuts as the Scenes tool does, timed: an emulator's time, not a phone's. */
    @Test
    fun tenSecondsAreSearched() {
        val long = TestMedia.longTextureVideo(context)
        val started = SystemClock.elapsedRealtime()

        val cuts = runBlocking { finder.find(long, PROJECT, 0, long.durationUs) {} }

        val tookMs = SystemClock.elapsedRealtime() - started
        Log.w("FfDiag", "scenes: ${long.durationUs / 1_000} ms of footage in $tookMs ms, ${secondsPerMinute(tookMs, long.durationUs)} s per minute, ${cuts.size} cuts")
        assertTrue("$cuts", cuts.all { it in 0..long.durationUs })
    }

    @Test
    fun oneColourHasNoCuts() {
        val red = TestMedia.solidVideo(context, Color.RED, "red")

        assertEquals(emptyList<Long>(), runBlocking { finder.find(red, PROJECT, 0, red.durationUs) {} })
    }

    @Test
    fun missingFileCannotBeRead() {
        val gone = TestMedia.stepsVideo(context).copy(id = "gone", uri = Uri.fromFile(File(context.cacheDir, "no-such-file.mp4")).toString())

        assertThrows(IOException::class.java) { runBlocking { finder.find(gone, PROJECT, 0, 2_000_000) {} } }
    }

    private companion object {
        const val PROJECT = "scene-device-test"
        const val ONE_FRAME_US = 33_334L
    }
}
