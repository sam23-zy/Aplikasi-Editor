package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.frameflow.studio.core.media.capabilities.AndroidEncoderCatalog
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.GallerySaver
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.export.VideoExporter
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports real media through [VideoExporter], as the Export screen will, and reads back what came
 * out: the codec, size, bitrate and frame rate; a colour grade; cancelling; a missing clip; and
 * saving into the gallery. The project is 4:3, so 480p is 640×480.
 */
@RunWith(AndroidJUnit4::class)
class ExportDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val catalog = AndroidEncoderCatalog()
    private val exporter = VideoExporter(context, DeviceMedia.factory(context), catalog)
    private val asset by lazy { TestMedia.twoColourVideo(context) }

    private fun settings(
        resolution: ResolutionPreset = ResolutionPreset.P480,
        frameRate: Int = 30,
        codec: VideoCodec = VideoCodec.H264,
        quality: ExportQuality = ExportQuality.RECOMMENDED,
    ) = VideoExportSettings(resolution, frameRate, codec, quality, audioKbps = 128)

    private fun output() = File(context.cacheDir, "export-test-${System.nanoTime()}.mp4")

    /** The whole test video as the project's one clip. */
    private fun whole() = DeviceMedia.project(asset, listOf(DeviceMedia.wholeClip(asset)))

    private fun export(document: ProjectDocument, settings: VideoExportSettings): File {
        val output = output()
        val progress = runBlocking { exporter.export(document, emptySet(), settings, output).toList() }
        assertEquals("progress starts at 0", 0, progress.first())
        assertEquals("progress ends at 100", 100, progress.last())
        assertEquals("progress only goes up: $progress", progress.sorted(), progress)
        return output
    }

    @Test
    fun h264At480pHasTheRightSizeAndCodec() {
        val file = export(whole(), settings())

        val video = DeviceMedia.trackFormat(file, "video/")
        assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, video.getString(MediaFormat.KEY_MIME))
        assertEquals(640, video.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(480, video.getInteger(MediaFormat.KEY_HEIGHT))
        assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, DeviceMedia.trackFormat(file, "audio/").getString(MediaFormat.KEY_MIME))
    }

    /** Hardware encoding off: a software encoder makes the file, or every encoder where the phone has none. */
    @Test
    fun softwareEncodersMakeAWorkingFile() {
        val file = export(whole(), settings().copy(softwareEncoders = true))

        val video = DeviceMedia.trackFormat(file, "video/")
        assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, video.getString(MediaFormat.KEY_MIME))
        assertEquals(640, video.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(480, video.getInteger(MediaFormat.KEY_HEIGHT))
    }

    /**
     * Hardware encoding off, at the highest quality, on film grain over a detailed picture: new
     * detail in every frame, the hardest work for an encoder. Android 8's software encoder stopped
     * on such frames at a test's own 8 Mbit/s (run 81); the app's own bitrate must go through.
     */
    @Test
    fun softwareEncodersTakeFilmGrainAtTheHighestQuality() {
        val picture = TestMedia.texturePicture(context)
        val clip = Clip("c1", picture.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_500_000)
            .copy(effects = listOf(EffectChoice(EffectKind.FILM, intensity = 1f)))

        val file = export(DeviceMedia.project(picture, listOf(clip)), settings(quality = ExportQuality.HIGHER).copy(softwareEncoders = true))

        assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, DeviceMedia.trackFormat(file, "video/").getString(MediaFormat.KEY_MIME))
        assertTrue("The file is ${DeviceMedia.durationUs(file)} µs long", DeviceMedia.durationUs(file) >= 1_400_000)
    }

    @Test
    fun h265WhenAvailable() {
        assumeTrue("This device has no H.265 encoder for 640×480", catalog.supports(VideoCodec.H265, 640, 480, 30))

        val file = export(whole(), settings(codec = VideoCodec.H265))

        val video = DeviceMedia.trackFormat(file, "video/")
        assertEquals(MediaFormat.MIMETYPE_VIDEO_HEVC, video.getString(MediaFormat.KEY_MIME))
        assertEquals(640, video.getInteger(MediaFormat.KEY_WIDTH))
    }

    @Test
    fun bitrateFollowsTheRequest() {
        val texture = TestMedia.textureVideo(context)
        val project = DeviceMedia.project(texture, listOf(DeviceMedia.wholeClip(texture)))

        // Asked for and found, in bit/s, for the smallest and the largest quality.
        val (smaller, higher) = listOf(ExportQuality.SMALLER, ExportQuality.HIGHER).map { quality ->
            val chosen = settings(quality = quality)
            val requested = ExportRules.videoBitrate(chosen.resolution, chosen.frameRate, chosen.codec, chosen.quality, catalog)
            val file = export(project, chosen)
            requested to DeviceMedia.videoSamples(file).second * 8 * 1_000_000.0 / DeviceMedia.durationUs(file)
        }

        val found = "Smaller asked ${smaller.first}, has ${smaller.second}; Higher asked ${higher.first}, has ${higher.second}"
        for ((requested, actual) in listOf(smaller, higher)) {
            assertTrue(found, actual in requested * 0.3..requested * 2.5)
        }
        assertTrue(found, higher.second >= smaller.second * 1.25)
    }

    @Test
    fun frameRateIsCappedNeverRaised() {
        val at24 = DeviceMedia.framesPerSecond(export(whole(), settings(frameRate = 24)))
        val at60 = DeviceMedia.framesPerSecond(export(whole(), settings(frameRate = 60)))

        assertTrue("30 fps footage exported at 24 fps has $at24 frames a second", at24 in 20.0..25.0)
        assertTrue("30 fps footage exported at 60 fps has $at60 frames a second", at60 in 27.0..31.0)
    }

    @Test
    fun photoOnlyProjectExportsAtTheChosenFrameRate() {
        val photo = TestMedia.twoColourPicture(context)
        val still = Clip(id = "p1", assetId = photo.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000)

        val file = export(DeviceMedia.project(photo, listOf(still)), settings(frameRate = 24))

        assertEquals(640, DeviceMedia.trackFormat(file, "video/").getInteger(MediaFormat.KEY_WIDTH))
        val fps = DeviceMedia.framesPerSecond(file)
        assertTrue("a photo exported at 24 fps has $fps frames a second", fps in 22.0..26.0)
        val frame = DeviceMedia.frameAt(file, 500_000)
        assertEquals("red", frame.colourAt(0.25f, 0.5f))
        assertEquals("blue", frame.colourAt(0.75f, 0.5f))
    }

    @Test
    fun gradedClipExports() {
        val mono = DeviceMedia.wholeClip(asset).copy(grade = ColorGrade(filter = FilterChoice.builtin("mono")))

        val frame = DeviceMedia.frameAt(export(DeviceMedia.project(asset, listOf(mono)), settings()), 500_000)

        for (x in listOf(0.15f, 0.3f, 0.7f, 0.85f)) for (y in listOf(0.25f, 0.5f, 0.75f)) {
            val pixel = frame.getPixel((x * frame.width).toInt(), (y * frame.height).toInt())
            val channels = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            assertTrue("($x, $y) is $channels", channels.max() - channels.min() <= 12)
        }
    }

    /** Ten seconds of busy footage exported at 1080p, timed: an emulator's time, not a phone's. */
    @Test
    fun tenSecondsExportAt1080p() {
        val long = TestMedia.longTextureVideo(context)
        val started = SystemClock.elapsedRealtime()

        val file = export(DeviceMedia.project(long, listOf(DeviceMedia.wholeClip(long))), settings(resolution = ResolutionPreset.P1080))

        val tookMs = SystemClock.elapsedRealtime() - started
        val video = DeviceMedia.trackFormat(file, "video/")
        val width = video.getInteger(MediaFormat.KEY_WIDTH)
        val height = video.getInteger(MediaFormat.KEY_HEIGHT)
        Log.w("FfDiag", "export 10 s at 1080p: $tookMs ms, $width × $height")
        assertEquals("the short side", 1080, minOf(width, height))
        assertTrue("The file is ${DeviceMedia.durationUs(file)} µs long", abs(DeviceMedia.durationUs(file) - long.durationUs) <= 200_000)
    }

    @Test
    fun cancelLeavesNoFile() {
        val long = DeviceMedia.project(asset, List(8) { DeviceMedia.wholeClip(asset, id = "c$it") })
        val output = output()
        var writtenWhileRunning = false

        runBlocking {
            exporter.export(long, emptySet(), settings(resolution = ResolutionPreset.P1080), output).first { percent ->
                (percent >= 10).also { reached -> if (reached) writtenWhileRunning = output.exists() }
            }
        }

        assertTrue("the export had started writing", writtenWhileRunning)
        assertFalse("cancelling deletes the partial file", output.exists())
        Thread.sleep(1_000)
        assertFalse("nothing writes the file after cancelling", output.exists())
    }

    @Test
    fun export_missingSourceFailsAndLeavesNoFile() {
        val copy = File(context.cacheDir, "soon-gone.mp4")
        File(checkNotNull(Uri.parse(asset.uri).path)).copyTo(copy, overwrite = true)
        val gone = asset.copy(id = "gone", uri = Uri.fromFile(copy).toString())
        copy.delete()
        val output = output()

        val failure = assertThrows(ExportFailure::class.java) {
            runBlocking { exporter.export(DeviceMedia.project(gone, listOf(DeviceMedia.wholeClip(gone))), emptySet(), settings(), output).toList() }
        }

        assertEquals(ExportFailure.Reason.MEDIA_MISSING, failure.reason)
        assertFalse(output.exists())
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
    fun galleryReceivesVideoAndPhoto() {
        /** The item's folder, type and whether it is still being written. */
        fun row(uri: Uri): Triple<String, String, Int> {
            val columns = arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.IS_PENDING)
            return checkNotNull(context.contentResolver.query(uri, columns, null, null, null)).use { cursor ->
                assertTrue("$uri is in the gallery", cursor.moveToFirst())
                Triple(cursor.getString(0), cursor.getString(1), cursor.getInt(2))
            }
        }

        val saver = GallerySaver(context)
        val video = export(whole(), settings())
        val photo = File(context.cacheDir, "export-test.jpg").apply {
            val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        }
        val stamp = System.currentTimeMillis()

        val videoUri = runBlocking { saver.save(video, "FRAMEFLOW test $stamp.mp4", "video/mp4", SavedKind.VIDEO) }
        val photoUri = runBlocking { saver.save(photo, "FRAMEFLOW test $stamp.jpg", "image/jpeg", SavedKind.PHOTO) }
        try {
            assertEquals(Triple("Movies/FRAMEFLOW/", "video/mp4", 0), row(videoUri))
            assertEquals(Triple("Pictures/FRAMEFLOW/", "image/jpeg", 0), row(photoUri))
            val copied = checkNotNull(context.contentResolver.openInputStream(videoUri)).use { it.readBytes() }
            assertTrue("the gallery holds the render's bytes", copied.contentEquals(video.readBytes()))
        } finally {
            context.contentResolver.delete(videoUri, null, null)
            context.contentResolver.delete(photoUri, null, null)
        }
    }
}
