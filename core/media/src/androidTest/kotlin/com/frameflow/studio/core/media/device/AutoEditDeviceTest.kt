package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.ai.AnswerChecker
import com.frameflow.studio.core.autoedit.ai.AnswerReader
import com.frameflow.studio.core.autoedit.ai.BuildRequest
import com.frameflow.studio.core.autoedit.ai.EditBuilder
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditClips
import com.frameflow.studio.core.autoedit.music.MusicTrack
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

/**
 * Auto Edit's last steps on the phone, with no network: real clips are read, a fixed answer (as
 * the AI would give it) is read, checked and built with a library track, and the edit exports and
 * plays to its length.
 */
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
    fun anEditBuiltFromAFixedAnswerExportsAndPlays() {
        val clips = listOf(TestMedia.stepsVideo(context), TestMedia.solidVideo(context, Color.RED, "red"))
        val analyses = runBlocking { analyzer.analyzeAll(clips) { _, _ -> } }
        val track = MusicTrack.OPEN_ROAD
        runBlocking { library.ensure(track) }
        val numbered = EditClips.of(clips.map { PlanItem(it, analyses[it.id]) })
        val choices = EditChoices()

        val answer = checkNotNull(AnswerReader.read(ANSWER)) { "the answer reads" }
        val edit = checkNotNull(AnswerChecker.check(answer, numbered, choices)) { "the answer passes the checks" }
        assertEquals(2, edit.segments.size)
        assertEquals(track, edit.music)
        var next = 0
        val built = EditBuilder.build(
            BuildRequest(
                edit = edit,
                clips = numbered,
                choices = choices,
                aspect = null,
                music = PlanMusic(library.asset(track, "music", nowMillis = 1), track.beatGrid(), startUs = 0),
                musicFailed = false,
                resolution = ResolutionPreset.P480,
                frameRate = 30,
                defaultAspect = AspectChoice.AUTO,
                fallbackName = "Auto edit",
                nowMillis = 1,
                newId = { "n${next++}" },
            ),
        )
        assertEquals(2, built.clipsUsed)
        assertTrue(built.document.timeline.tracks.any { it.kind == TrackKind.AUDIO })

        val settings = VideoExportSettings(ResolutionPreset.P480, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, audioKbps = 128)
        val progress = runBlocking { exporter.export(built.document, emptySet(), settings, output).toList() }

        assertEquals(100, progress.last())
        DeviceMedia.trackFormat(output, "video/")
        DeviceMedia.trackFormat(output, "audio/")
        val lengthUs = DeviceMedia.durationUs(output)
        assertTrue("$lengthUs µs for an edit of ${built.durationUs} µs", abs(lengthUs - built.durationUs) <= 100_000)
        assertTrue("the music is heard", DeviceMedia.audioRms(output) > 0.01)
        DeviceMedia.frameAt(output, 0)
    }

    private companion object {
        /** Two moments, the clips' own sound off, under Open Road. */
        val ANSWER = """
            {
              "summary": "Four colours, then red.",
              "style": "travel",
              "aspect": "16:9",
              "music": "open-road",
              "segments": [
                {"clip": 1, "start": 0.2, "end": 1.8, "transition": "cut", "sound": false},
                {"clip": 2, "start": 0.2, "end": 1.6, "transition": "dissolve", "sound": false}
              ]
            }
        """.trimIndent()
    }
}
