package com.frameflow.studio.core.media.device

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.capabilities.AndroidEncoderCatalog
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.export.VideoExporter
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An export in which nothing plays sound still has an audio track, for players that expect one,
 * but asks the encoder for 32 kbps rather than the music setting's 192.
 */
@RunWith(AndroidJUnit4::class)
class SilentExportDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val exporter = VideoExporter(context, DeviceMedia.factory(context), AndroidEncoderCatalog())

    @Test
    fun silentExportsAudioAveragesAtMost48Kbps() {
        val asset = TestMedia.twoColourVideo(context)
        // Five whole 2 s clips: 10 s, every one at volume 0.
        val clips = List(CLIPS) { DeviceMedia.wholeClip(asset, id = "c$it").copy(volume = 0f) }
        val settings = VideoExportSettings(ResolutionPreset.P720, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, audioKbps = 192)
        val output = File(context.cacheDir, "silent-export-${System.nanoTime()}.mp4")

        try {
            val progress = runBlocking { exporter.export(DeviceMedia.project(asset, clips), emptySet(), settings, output).toList() }
            assertEquals(100, progress.last())

            val (bytes, durationUs) = audioTrackSize(output)
            val bitsPerSecond = bytes * 8.0 * 1_000_000 / durationUs
            Log.w("FfDiag", "silent export: file ${output.length()} B, audio ${bitsPerSecond.toLong()} bit/s")
            assertTrue("the silent track averages $bitsPerSecond bit/s", bitsPerSecond <= MAX_SILENT_BPS)
        } finally {
            output.delete()
        }
    }

    /** The audio track's bytes and its length. */
    private fun audioTrackSize(file: File): Pair<Long, Long> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            }
            checkNotNull(track) { "The export has no audio track" }
            extractor.selectTrack(track)
            val buffer = ByteBuffer.allocate(BUFFER_BYTES)
            var bytes = 0L
            var lastUs = 0L
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                bytes += size
                lastUs = extractor.sampleTime
                extractor.advance()
            }
            val format = extractor.getTrackFormat(track)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else lastUs
            check(durationUs > 0) { "The audio track has no length" }
            return bytes to durationUs
        } finally {
            extractor.release()
        }
    }

    private companion object {
        const val CLIPS = 5
        const val MAX_SILENT_BPS = 48_000.0
        const val BUFFER_BYTES = 256 * 1024
    }
}
