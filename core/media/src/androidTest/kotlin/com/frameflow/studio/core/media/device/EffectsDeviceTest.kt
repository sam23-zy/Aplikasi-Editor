package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MediaAsset
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports clips with each effect through the app's composition and compares the frames that come
 * out, with one another and with the same clips without it. Exports are made at a rich bitrate, so
 * the encoder keeps grain and noise and adds little of its own. Frames are read at whole frames of
 * 30 fps, so no reading falls between two.
 */
@RunWith(AndroidJUnit4::class)
class EffectsDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory by lazy { DeviceMedia.factory(context) }

    @Test
    fun everyEffectAtZeroLeavesThePictureAndAtFullChangesIt() {
        val texture = TestMedia.textureVideo(context)
        val clip = Clip("c1", texture.id, startUs = 0, sourceStartUs = 0, sourceEndUs = SHORT_US)
        val plain = frameAt(texture, listOf(clip), HALF_SECOND_US)

        val report = mutableListOf<String>()
        var wrong = false
        for (kind in EffectKind.entries - EffectKind.NOISE_REDUCTION) {
            val atNone = meanDifference(plain, frameAt(texture, listOf(clip.with(kind, 0f)), HALF_SECOND_US))
            val atFull = meanDifference(plain, frameAt(texture, listOf(clip.with(kind, 1f)), HALF_SECOND_US))
            report += "$kind %.2f at 0, %.2f at 1".format(atNone, atFull)
            if (atNone >= 2.0 || atFull <= 6.0) wrong = true
        }

        assertTrue("mean differences from the clip without its effect: $report", !wrong)
    }

    @Test
    fun animatedEffectsChangeOverTime() {
        val still = TestMedia.texturePicture(context)
        val clip = Clip("c1", still.id, startUs = 0, sourceStartUs = 0, sourceEndUs = STILL_US)

        val report = mutableListOf<String>()
        var wrong = false
        for (kind in ANIMATED) {
            // At the encoder's own bitrate for the size, near what the app asks: Android 8's software
            // encoder stops on these frames at the rich bitrate.
            val file = export(still, listOf(clip.with(kind, 1f)), videoBps = null)
            val difference = meanDifference(DeviceMedia.frameAt(file, EARLY_US), DeviceMedia.frameAt(file, LATE_US))
            report += "$kind %.2f".format(difference)
            if (difference <= 3.0) wrong = true
        }

        assertTrue("mean differences between $EARLY_US µs and $LATE_US µs of a still picture: $report", !wrong)
    }

    @Test
    fun blurSoftensTheEdge() {
        // Red on the left, blue on the right: blurred, the two mix next to the edge.
        val twoColours = TestMedia.twoColourVideo(context)
        val clip = Clip("c1", twoColours.id, startUs = 0, sourceStartUs = 0, sourceEndUs = SHORT_US).with(EffectKind.BLUR, 1f)

        val frame = frameAt(twoColours, listOf(clip), HALF_SECOND_US)

        val pixel = frame.getPixel(frame.width / 2 - 2, frame.height / 2)
        assertTrue(
            "two pixels left of the edge is rgb(${Color.red(pixel)}, ${Color.green(pixel)}, ${Color.blue(pixel)})",
            Color.red(pixel) > 40 && Color.blue(pixel) > 40,
        )
        assertEquals("red", frame.colourAt(0.1f, 0.5f))
        assertEquals("blue", frame.colourAt(0.9f, 0.5f))
    }

    @Test
    fun noiseReductionQuietsNoise() {
        val noise = TestMedia.noiseVideo(context)
        val clip = Clip("c1", noise.id, startUs = 0, sourceStartUs = 0, sourceEndUs = SHORT_US)

        val noisy = localVariance(frameAt(noise, listOf(clip), HALF_SECOND_US))
        val quiet = localVariance(frameAt(noise, listOf(clip.with(EffectKind.NOISE_REDUCTION, 1f)), HALF_SECOND_US))

        assertTrue("the mean variance in 3×3 windows went from %.1f to %.1f".format(noisy, quiet), quiet <= noisy * 2 / 3)
    }

    @Test
    fun effectTimeCountsFromTheClipStart() {
        // A still picture shaking: at the same time into the clip, the frame is the same however
        // late the clip starts; at another time it is not.
        val still = TestMedia.texturePicture(context)
        val shaking = Clip("s", still.id, startUs = 0, sourceStartUs = 0, sourceEndUs = STILL_US).with(EffectKind.SHAKE, 1f)
        val before = Clip("c1", still.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000)
        val first = export(still, listOf(shaking))
        val later = DeviceMedia.frameAt(export(still, listOf(before, shaking)), 1_000_000 + EARLY_US)

        val same = meanDifference(DeviceMedia.frameAt(first, EARLY_US), later)
        val other = meanDifference(DeviceMedia.frameAt(first, LATE_US), later)

        // Two encodings differ a little even where their pictures are the same (3.3 on Android 16):
        // the same moment must be far closer than another one.
        assertTrue("%.2f from the frame at the same time into the clip, %.2f from another".format(same, other), same < 6.0 && other > 5 * same)
    }

    private fun Clip.with(kind: EffectKind, intensity: Float): Clip = copy(effects = listOf(EffectChoice(kind, intensity)))

    private fun frameAt(asset: MediaAsset, clips: List<Clip>, timeUs: Long): Bitmap = DeviceMedia.frameAt(export(asset, clips), timeUs)

    /** [clips] of [asset] on the main track, exported at [videoBps] ([RICH_BPS] unless said). */
    private fun export(asset: MediaAsset, clips: List<Clip>, videoBps: Int? = RICH_BPS): File {
        val composition = checkNotNull(factory.build(DeviceMedia.project(asset, clips), offlineAssetIds = emptySet()))
        val output = File.createTempFile("effects", ".mp4", context.cacheDir)
        DeviceMedia.render(context, composition, output, videoBps)
        return output
    }

    /** The mean absolute difference of the two pictures' channels, 0..255. */
    private fun meanDifference(a: Bitmap, b: Bitmap): Double {
        check(a.width == b.width && a.height == b.height) { "${a.width}×${a.height} against ${b.width}×${b.height}" }
        var sum = 0L
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val p = a.getPixel(x, y)
            val q = b.getPixel(x, y)
            sum += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q))
        }
        return sum / (3.0 * a.width * a.height)
    }

    /** The mean, over 3×3 windows side by side, of the variance of the brightness inside each. */
    private fun localVariance(frame: Bitmap): Double {
        var total = 0.0
        var windows = 0
        for (top in 0..frame.height - 3 step 3) for (left in 0..frame.width - 3 step 3) {
            val values = DoubleArray(9) { i ->
                val p = frame.getPixel(left + i % 3, top + i / 3)
                (Color.red(p) + Color.green(p) + Color.blue(p)) / 3.0
            }
            val mean = values.average()
            total += values.sumOf { (it - mean) * (it - mean) } / values.size
            windows++
        }
        return total / windows
    }

    private companion object {
        val ANIMATED = listOf(EffectKind.GLITCH, EffectKind.VHS, EffectKind.FILM, EffectKind.LIGHT_LEAK, EffectKind.SHAKE, EffectKind.WAVE)

        /** Clips long enough for the frame read from them, and short enough to export quickly. */
        const val SHORT_US = 700_000L
        const val STILL_US = 1_500_000L

        const val HALF_SECOND_US = 500_000L

        /** Frames 9 and 39 of 30 fps. */
        const val EARLY_US = 300_000L
        const val LATE_US = 1_300_000L

        /** As rich as the test media's own, which the emulator's encoder makes. */
        const val RICH_BPS = 8_000_000
    }
}
