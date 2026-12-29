package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.template.TemplateBuilder
import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.autoedit.template.TemplateRequest
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.analysis.RetrieverMediaAnalyzer
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.TemplateAssets
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.audio.SynthMusicLibrary
import com.frameflow.studio.core.media.capabilities.AndroidEncoderCatalog
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.export.VideoExporter
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.BuiltinFont
import com.frameflow.studio.core.media.text.BuiltinFonts
import com.frameflow.studio.core.media.text.FontSource
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A template filled on the phone from start to end: real clips looked through, the template's own
 * music, stickers and sounds made, the edit built and exported. Its titles are drawn in the fonts
 * the app carries, found as the app finds them: its own first, then the phone's.
 */
@RunWith(AndroidJUnit4::class)
class TemplateDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context).copy(analysis = File(context.cacheDir, "template-device-test"))
    private val analyzer = RetrieverMediaAnalyzer(context, FrameSampler(context), AnalysisCache(dirs), Dispatchers.IO)
    private val music = SynthMusicLibrary(dirs, Dispatchers.IO)
    private val assets = TemplateAssets(ArtLibrary(dirs, Dispatchers.IO), SoundLibrary(dirs, Dispatchers.IO), Clock { 1 })
    private val bundled = BuiltinFonts(context)
    private val fonts = object : FontSource {
        override fun typeface(fontId: String): Typeface? = bundled.typeface(fontId) ?: SystemFonts.typeface(fontId)

        override suspend fun warm(fontIds: Collection<String>) = SystemFonts.warm(fontIds)
    }
    private val factory = CompositionFactory(BuiltInLutSource(), MediaLocator(dirs), TextRenderer(fonts), Dispatchers.IO)
    private val exporter = VideoExporter(context, factory, AndroidEncoderCatalog())
    private val output = File(context.cacheDir, "template-${System.nanoTime()}.mp4")

    @After
    fun clear() {
        dirs.analysis.deleteRecursively()
        dirs.art.deleteRecursively()
        output.delete()
    }

    @Test
    fun aFilledTemplateExports() {
        val clips = listOf(TestMedia.stepsVideo(context), TestMedia.solidVideo(context, Color.RED, "red"), TestMedia.textureVideo(context))
        val analyses = runBlocking { analyzer.analyzeAll(clips) { _, _ -> } }
        val template = checkNotNull(TemplateLibrary.byId("loop-it"))
        val track = checkNotNull(MusicTrack.byId(checkNotNull(template.music).trackId))
        runBlocking { music.ensure(track) }
        val media = runBlocking { assets.prepare(template) }
        assertNotNull("the arrow sticker is made", media.art(template.overlays.single().uri))
        assertTrue("its sounds are made", template.sounds.all { media.sound(it.soundId) != null })
        var next = 0

        val plan = TemplateBuilder.build(
            TemplateRequest(
                template = template,
                items = clips.map { PlanItem(it, analyses[it.id]) },
                music = PlanMusic(music.asset(track, "music", nowMillis = 1), track.beatGrid(), startUs = 0),
                media = media,
                resolution = ResolutionPreset.P480,
                frameRate = FPS,
                nowMillis = 1,
                newId = { "n${next++}" },
            ),
        )
        assertEquals(clips.size, analyses.size)
        assertTrue("every clip is used: ${plan.leftOut}", plan.leftOut.isEmpty())
        assertEquals(template.slots.size, plan.clipCount)
        val kinds = plan.document.timeline.tracks.map { it.kind }.toSet()
        assertTrue("music and sounds, a sticker and titles: $kinds", kinds.containsAll(listOf(TrackKind.AUDIO, TrackKind.OVERLAY, TrackKind.TEXT)))

        val settings = VideoExportSettings(ResolutionPreset.P480, FPS, VideoCodec.H264, ExportQuality.RECOMMENDED, audioKbps = 128)
        val progress = runBlocking { exporter.export(plan.document, emptySet(), settings, output).toList() }

        assertEquals(100, progress.last())
        val lengthUs = DeviceMedia.durationUs(output)
        assertTrue("$lengthUs µs for a template of ${plan.durationUs} µs", abs(lengthUs - plan.durationUs) <= FRAME_US)
        val frames = DeviceMedia.videoSamples(output).first
        val expectedFrames = FPS * plan.durationUs / 1_000_000.0
        assertTrue("$frames frames for $expectedFrames", abs(frames - expectedFrames) <= 2)
        DeviceMedia.trackFormat(output, "audio/")
        assertTrue("the music is heard", DeviceMedia.audioRms(output) > 0.01)
    }

    @Test
    fun theTenFontsLoad() {
        val sans = Paint().apply { textSize = 64f }.measureText(SAMPLE)

        for (font in BuiltinFont.entries) {
            val typeface = bundled.typeface(font.fontId)
            assertNotNull(font.displayName, typeface)
            // A display font sets the same words at its own width: the file was read, not stood in for.
            val width = Paint().apply { this.typeface = typeface; textSize = 64f }.measureText(SAMPLE)
            assertNotEquals(font.displayName, sans, width, 0.5f)
        }
        assertEquals(10, BuiltinFont.entries.size)
    }

    private companion object {
        const val FPS = 30

        /** One frame at [FPS], rounded up. */
        const val FRAME_US = 33_334L

        const val SAMPLE = "FRAMEFLOW Studio 0123"
    }
}
