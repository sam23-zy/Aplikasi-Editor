package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.analysis.RetrieverMediaAnalyzer
import com.frameflow.studio.core.model.MediaAsset
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Videos and photos measured from their real frames and sound by the phone's decoders. */
@RunWith(AndroidJUnit4::class)
class AnalysisDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context).copy(analysis = File(context.cacheDir, "analysis-device-test"))
    private val cache = AnalysisCache(dirs)
    private val analyzer = RetrieverMediaAnalyzer(context, FrameSampler(context), cache, Dispatchers.IO)

    @After
    fun clearTheCache() {
        dirs.analysis.deleteRecursively()
    }

    private fun analysisOf(asset: MediaAsset): MediaAnalysis = checkNotNull(runBlocking { analyzer.analyze(asset) }) { "no analysis of ${asset.id}" }

    @Test
    fun stepsVideoShowsItsColourChanges() {
        val steps = TestMedia.stepsVideo(context)
        val analysis = analysisOf(steps)

        val seen = "boundaries ${analysis.boundariesUs}, samples ${analysis.samples.map { it.atUs }}, key frames ${FrameSampler(context).keyFrameTimes(steps.uri)}"
        assertTrue(seen, analysis.samples.isNotEmpty())
        assertTrue(seen, analysis.samples.all { it.atUs in 0 until 2_000_000 })
        assertTrue(seen, analysis.boundariesUs.isNotEmpty())
        for (boundary in analysis.boundariesUs) {
            assertTrue("$boundary", boundary in 1 until 2_000_000)
            assertTrue("$boundary", listOf(500_000L, 1_000_000L, 1_500_000L).any { abs(it - boundary) <= 600_000 })
        }
    }

    @Test
    fun turningTextureMovesMoreThanASolidColour() {
        val texture = analysisOf(TestMedia.textureVideo(context))
        val solid = analysisOf(TestMedia.solidVideo(context, Color.RED, "red"))

        val turning = texture.samples.map { it.motion }.average()
        val still = solid.samples.map { it.motion }.average()
        assertTrue("texture $turning, solid $still", turning > 5 * still + 0.001)
    }

    /** Ten seconds analysed as Auto Edit analyses footage, timed: an emulator's time, not a phone's. */
    @Test
    fun tenSecondsAreAnalysed() {
        val long = TestMedia.longTextureVideo(context)
        val started = SystemClock.elapsedRealtime()

        val analysis = analysisOf(long)

        val tookMs = SystemClock.elapsedRealtime() - started
        Log.w("FfDiag", "auto edit analysis: ${long.durationUs / 1_000} ms of footage in $tookMs ms, ${secondsPerMinute(tookMs, long.durationUs)} s per minute")
        assertTrue("samples ${analysis.samples.map { it.atUs }}", analysis.samples.isNotEmpty())
        assertTrue("samples ${analysis.samples.map { it.atUs }}", analysis.samples.all { it.atUs in 0 until long.durationUs })
    }

    @Test
    fun darkAndBrightFootageDifferInLuma() {
        val dark = analysisOf(TestMedia.solidVideo(context, 0xFF202020.toInt(), "dark-grey"))
        val bright = analysisOf(TestMedia.solidVideo(context, 0xFFE0E0E0.toInt(), "light-grey"))

        assertTrue(dark.samples.map { it.metrics.meanLuma }.toString(), dark.samples.all { it.metrics.meanLuma < 0.2f })
        assertTrue(bright.samples.map { it.metrics.meanLuma }.toString(), bright.samples.all { it.metrics.meanLuma > 0.8f })
    }

    @Test
    fun loudnessFollowsTheSound() {
        val steps = TestMedia.stepsVideo(context)

        val loud = analysisOf(steps)
        val silent = analysisOf(TestMedia.silent(context, steps))

        assertEquals(loud.loudnessDb.toString(), 8.0, loud.loudnessDb.size.toDouble(), 1.0)
        // The last window may hold only the encoder's padding after the tone.
        assertTrue(loud.loudnessDb.toString(), loud.loudnessDb.dropLast(1).all { it > -40f })
        assertEquals(emptyList<Float>(), silent.loudnessDb)
        assertTrue(silent.samples.isNotEmpty())
    }

    @Test
    fun photoHasOneStillSample() {
        val analysis = analysisOf(TestMedia.texturePicture(context))

        val sample = analysis.samples.single()
        assertEquals(0L, sample.atUs)
        assertEquals(0f, sample.motion)
        assertTrue(sample.metrics.sharpness > 0f && sample.metrics.contrast > 0f)
        assertEquals(emptyList<Float>(), analysis.loudnessDb)
        assertEquals(emptyList<Long>(), analysis.boundariesUs)
    }

    @Test
    fun secondAnalysisComesFromTheCache() {
        val video = TestMedia.solidVideo(context, Color.BLUE, "blue")
        val first = analysisOf(video)
        assertTrue(cache.sizeBytes() > 0)
        // Mark the kept analysis, so only a read of the cache can give the mark back.
        cache.put(cache.keyOf(video), first.copy(boundariesUs = listOf(42)))

        val second = analysisOf(video)

        assertEquals(listOf(42L), second.boundariesUs)
    }

    @Test
    fun missingFileGivesNoAnalysis() {
        val gone = Uri.fromFile(File(context.cacheDir, "no-such-file.mp4")).toString()
        val missingVideo = TestMedia.solidVideo(context, Color.RED, "red").copy(id = "gone-video", uri = gone)
        val missingPhoto = TestMedia.texturePicture(context).copy(id = "gone-photo", uri = gone.replace(".mp4", ".png"))

        assertNull(runBlocking { analyzer.analyze(missingVideo) })
        assertNull(runBlocking { analyzer.analyze(missingPhoto) })
    }

    @Test
    fun analyzeAllCountsEveryItem() {
        val red = TestMedia.solidVideo(context, Color.RED, "red")
        val photo = TestMedia.texturePicture(context)
        val gone = red.copy(id = "gone", uri = Uri.fromFile(File(context.cacheDir, "no-such-file.mp4")).toString())
        val progress = mutableListOf<Pair<Int, Int>>()

        val results = runBlocking { analyzer.analyzeAll(listOf(red, gone, photo)) { done, total -> synchronized(progress) { progress += done to total } } }

        assertEquals(setOf(red.id, gone.id, photo.id), results.keys)
        assertNull(results[gone.id])
        assertNotNull(results[red.id])
        assertNotNull(results[photo.id])
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), progress)
    }
}
