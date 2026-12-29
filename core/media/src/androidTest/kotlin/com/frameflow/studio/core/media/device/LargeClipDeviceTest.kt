package com.frameflow.studio.core.media.device

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.preview.RenderTarget
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ResolutionPreset
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports a clip twice the size of its frame with Blur on it, and logs how long that took. Blur
 * and the colour work run on every pixel of the picture they are given, so a clip larger than the
 * frame costs more than it needs to until it is shrunk first.
 */
@RunWith(AndroidJUnit4::class)
class LargeClipDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun twiceFrameClipWithBlurExports() {
        val decoder = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            .findDecoderForFormat(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT))
        if (decoder == null) Log.w("FfDiag", "prefit twice-frame blur export: skipped, no decoder for ${WIDTH}x$HEIGHT")
        assumeTrue("This device has no decoder for ${WIDTH}x$HEIGHT H.264", decoder != null)

        val asset = fixture()
        val clip = DeviceMedia.wholeClip(asset).copy(effects = listOf(EffectChoice(EffectKind.BLUR)))
        val project = DeviceMedia.project(asset, listOf(clip))
            .copy(canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30))
        // Built as an export is, at the canvas's size; the preview's is at most 720p.
        val composition = checkNotNull(DeviceMedia.factory(context).build(project, offlineAssetIds = emptySet(), target = RenderTarget.Export(1080, 1920, 30)))
        val output = File(context.cacheDir, "twice-frame-blur.mp4")

        val started = SystemClock.elapsedRealtime()
        DeviceMedia.render(context, composition, output)
        val ms = SystemClock.elapsedRealtime() - started
        Log.w("FfDiag", "prefit twice-frame blur export: $ms ms ($LABEL)")

        val frame = DeviceMedia.frameAt(output, 1_000_000)
        assertEquals(1080, frame.width)
        assertEquals(1920, frame.height)
        val lengthUs = DeviceMedia.durationUs(output)
        assertTrue("the export lasts $lengthUs µs", abs(lengthUs - 2_000_000) <= 100_000)
    }

    /** The fixture copied out of the test APK, where the app can read it like any clip. */
    private fun fixture(): MediaAsset {
        val file = File(context.cacheDir, FIXTURE)
        InstrumentationRegistry.getInstrumentation().context.assets.open(FIXTURE).use { input ->
            file.outputStream().use(input::copyTo)
        }
        val probe = AndroidMediaProbe(context, IdGenerator { "twice-frame" }, Clock.System, Dispatchers.IO)
        return runBlocking { probe.probe(Uri.fromFile(file).toString()) }.getOrThrow()
    }

    private companion object {
        /** Which side of the pre-fit change this measurement is from. */
        private const val LABEL = "after"
        const val FIXTURE = "twice-frame-2160x3840.mp4"
        const val WIDTH = 2160
        const val HEIGHT = 3840
    }
}
