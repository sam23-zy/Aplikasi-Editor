package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditOptions
import com.frameflow.studio.core.autoedit.plan.AutoEditPlanner
import com.frameflow.studio.core.autoedit.plan.AutoEditRequest
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.analysis.RetrieverMediaAnalyzer
import com.frameflow.studio.core.media.audio.SynthMusicLibrary
import com.frameflow.studio.core.media.capabilities.AndroidEncoderCatalog
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.export.VideoExporter
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.VideoCodec
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Auto Edit from start to end on the phone: looking through real clips, planning, and exporting the plan. */
@RunWith(AndroidJUnit4::class)
class AutoEditDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context).copy(analysis = File(context.cacheDir, "autoedit-device-test"))
    private val analyzer = RetrieverMediaAnalyzer(context, FrameSampler(context), AnalysisCache(dirs), Dispatchers.IO)
    private val library = SynthMusicLibrary(dirs, Dispatchers.IO)
    private val exporter = VideoExporter(context, DeviceMedia.factory(context), AndroidEncoderCatalog())
    private val output = File(context.cacheDir, "autoedit-${System.nanoTime()}.mp4")

    @After
    fun clear() {
        dirs.analysis.deleteRecursively()
        output.delete()
    }

    @Test
    fun threeClipsBecomeAnEdit() {
        val clips = listOf(TestMedia.stepsVideo(context), TestMedia.solidVideo(context, Color.RED, "red"), TestMedia.textureVideo(context))
        val analyses = runBlocking { analyzer.analyzeAll(clips) { _, _ -> } }
        val track = MusicTrack.OPEN_ROAD
        runBlocking { library.ensure(track) }
        var next = 0
        val plan = AutoEditPlanner.plan(
            AutoEditRequest(
                items = clips.map { PlanItem(it, analyses[it.id]) },
                options = AutoEditOptions(style = AutoEditStyle.TRAVEL, music = MusicChoice.Library(track.id)),
                music = PlanMusic(library.asset(track, "music", nowMillis = 1), track.beatGrid(), startUs = 0),
                resolution = ResolutionPreset.P480,
                frameRate = 30,
                defaultAspect = AspectChoice.AUTO,
                fallbackName = "Auto edit",
                nowMillis = 1,
                newId = { "n${next++}" },
            ),
        )
        assertEquals(clips.size, analyses.size)
        assertTrue("every clip is used: ${plan.leftOut}", plan.leftOut.isEmpty())
        assertTrue(plan.document.timeline.tracks.any { it.kind == TrackKind.AUDIO })

        val settings = VideoExportSettings(ResolutionPreset.P480, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, audioKbps = 128)
        val progress = runBlocking { exporter.export(plan.document, emptySet(), settings, output).toList() }

        assertEquals(100, progress.last())
        DeviceMedia.trackFormat(output, "video/")
        DeviceMedia.trackFormat(output, "audio/")
        val lengthUs = DeviceMedia.durationUs(output)
        assertTrue("${lengthUs} µs for a plan of ${plan.durationUs} µs", abs(lengthUs - plan.durationUs) <= 100_000)
        assertTrue("the music is heard", DeviceMedia.audioRms(output) > 0.01)
        DeviceMedia.frameAt(output, 0)
    }
}
