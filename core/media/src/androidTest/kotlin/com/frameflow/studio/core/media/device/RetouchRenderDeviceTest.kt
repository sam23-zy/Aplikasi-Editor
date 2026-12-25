package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExporter
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A synthetic portrait retouched through the photo pipeline and read back. The 400 × 400 photo
 * is a skin-toned face oval on a blue background, with grey-brown eyes, dark brows, red lips and
 * yellowish teeth, every pixel with ±12 levels of noise; its [face] is the same shapes as found
 * faces are, so the masks fall where the picture shows them.
 */
@RunWith(AndroidJUnit4::class)
class RetouchRenderDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "retouch-render-test")
    private val exporter = PhotoExporter(context, BuiltInLutSource(), TextRenderer(SystemFonts))
    private val size = PixelSize(400, 400)

    private val oval = Ellipse(0.5f, 0.5f, 0.3f, 0.38f)
    private val leftEye = Ellipse(0.5f - 0.4f * 0.3f, 0.5f - 0.2f * 0.38f, 0.15f * 0.3f, 0.08f * 0.38f)
    private val rightEye = Ellipse(0.5f + 0.4f * 0.3f, 0.5f - 0.2f * 0.38f, 0.15f * 0.3f, 0.08f * 0.38f)
    private val leftBrow = Ellipse(0.5f - 0.4f * 0.3f, 0.5f - 0.35f * 0.38f, 0.2f * 0.3f, 0.03f * 0.38f)
    private val rightBrow = Ellipse(0.5f + 0.4f * 0.3f, 0.5f - 0.35f * 0.38f, 0.2f * 0.3f, 0.03f * 0.38f)
    private val lips = Ellipse(0.5f, 0.5f + 0.45f * 0.38f, 0.3f * 0.3f, 0.12f * 0.38f)
    private val mouth = Ellipse(0.5f, 0.5f + 0.45f * 0.38f, 0.22f * 0.3f, 0.06f * 0.38f)

    private val face = FaceShape(
        oval = oval.points(32),
        leftEye = leftEye.points(16),
        rightEye = rightEye.points(16),
        leftBrow = leftBrow.points(12),
        rightBrow = rightBrow.points(12),
        outerLips = lips.points(16),
        innerMouth = mouth.points(16),
    )

    @After
    fun clear() {
        root.deleteRecursively()
    }

    /** An ellipse round ([cx], [cy]) with radii [rx], [ry], as fractions of the photo. */
    private data class Ellipse(val cx: Float, val cy: Float, val rx: Float, val ry: Float) {
        fun points(count: Int) = List(count) { i ->
            val angle = 2 * PI * i / count
            FacePoint(cx + rx * cos(angle).toFloat(), cy + ry * sin(angle).toFloat())
        }

        /** Whether pixel ([x], [y]) of a 400 × 400 picture is inside, with the radii grown by [grow] pixels (or shrunk, when negative). */
        fun holds(x: Int, y: Int, grow: Float = 0f): Boolean {
            val dx = ((x + 0.5f) - cx * 400) / (rx * 400 + grow)
            val dy = ((y + 0.5f) - cy * 400) / (ry * 400 + grow)
            return dx * dx + dy * dy <= 1f
        }

        /** Whether pixel ([x], [y]) is within [share] of the way out from the centre. */
        fun core(x: Int, y: Int, share: Float): Boolean {
            val dx = ((x + 0.5f) - cx * 400) / (rx * 400 * share)
            val dy = ((y + 0.5f) - cy * 400) / (ry * 400 * share)
            return dx * dx + dy * dy <= 1f
        }
    }

    private val photo: MediaAsset by lazy {
        val random = Random(7)
        val bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        for (y in 0 until 400) for (x in 0 until 400) {
            val base = when {
                mouth.holds(x, y) -> TEETH
                lips.holds(x, y) -> LIPS
                leftEye.holds(x, y) || rightEye.holds(x, y) -> EYES
                leftBrow.holds(x, y) || rightBrow.holds(x, y) -> BROWS
                oval.holds(x, y) -> SKIN
                else -> BACKGROUND
            }
            val noise = random.nextInt(-12, 13)
            bitmap.setPixel(x, y, Color.rgb((Color.red(base) + noise).coerceIn(0, 255), (Color.green(base) + noise).coerceIn(0, 255), (Color.blue(base) + noise).coerceIn(0, 255)))
        }
        val file = File(root.apply { mkdirs() }, "portrait.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        MediaAsset(id = "portrait", uri = Uri.fromFile(file).toString(), kind = MediaKind.IMAGE, displayName = "portrait.png", mimeType = "image/png", width = 400, height = 400)
    }

    private fun export(retouch: PhotoRetouch?): Bitmap {
        val document = ProjectDocument(
            id = "retouch",
            name = "Retouch",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(photo),
            photo = PhotoEdit(retouch = retouch),
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        val spec = checkNotNull(PhotoSpec.of(document))
        val file = File(root.apply { mkdirs() }, "retouched.png")
        runBlocking { exporter.export(spec, size, PhotoFormat.PNG, quality = 100, output = file) }
        return checkNotNull(BitmapFactory.decodeFile(file.path)) { "The export did not decode" }
    }

    private fun retouch(smooth: Float = 0f, even: Float = 0f, eyes: Float = 0f, teeth: Float = 0f) =
        PhotoRetouch(listOf(face), smooth = smooth, even = even, eyes = eyes, teeth = teeth)

    @Test
    fun strengthZeroChangesNothing() {
        val plain = export(null)
        val zero = export(retouch())

        assertTrue("every strength at 0 changed pixels", plain.sameAs(zero))
    }

    @Test
    fun retouchChangesOnlyInsideTheFace() {
        val plain = export(null)
        val smoothed = export(retouch(smooth = 1f))

        assertUnchangedWhere(plain, smoothed, "outside the face") { x, y -> !oval.holds(x, y, grow = 0.05f * 0.3f * 400) }
        val cheeks = { x: Int, y: Int -> listOf(0.5f - 0.55f * 0.3f, 0.5f + 0.55f * 0.3f).any { cx -> abs(x + 0.5f - cx * 400) <= 16 && abs(y + 0.5f - 0.538f * 400) <= 16 } }
        val before = lumaVariance(plain, cheeks)
        val after = lumaVariance(smoothed, cheeks)
        Log.w("FfDiag", "retouch smooth: cheek noise variance $before before, $after after")
        assertTrue("variance $before → $after", after <= 0.7 * before)
    }

    @Test
    fun teethWhitenOnlyInTheMouth() {
        val plain = export(null)
        val white = export(retouch(teeth = 1f))

        assertUnchangedWhere(plain, white, "outside the mouth") { x, y -> !mouth.holds(x, y, grow = 5f) }
        val inside = { x: Int, y: Int -> mouth.core(x, y, 0.6f) }
        val saturationBefore = mean(plain, inside) { (max(it) - min(it)).toDouble() }
        val saturationAfter = mean(white, inside) { (max(it) - min(it)).toDouble() }
        val lightBefore = mean(plain, inside, ::luma)
        val lightAfter = mean(white, inside, ::luma)
        Log.w("FfDiag", "retouch teeth: saturation $saturationBefore → $saturationAfter, light $lightBefore → $lightAfter")
        assertTrue("saturation $saturationBefore → $saturationAfter", saturationAfter <= 0.85 * saturationBefore)
        assertTrue("light $lightBefore → $lightAfter", lightAfter >= lightBefore + 5)
    }

    @Test
    fun eyesBrighten() {
        val plain = export(null)
        val bright = export(retouch(eyes = 1f))

        assertUnchangedWhere(plain, bright, "outside the eyes") { x, y -> !leftEye.holds(x, y, grow = 5f) && !rightEye.holds(x, y, grow = 5f) }
        val inside = { x: Int, y: Int -> leftEye.core(x, y, 0.6f) || rightEye.core(x, y, 0.6f) }
        val before = mean(plain, inside, ::luma)
        val after = mean(bright, inside, ::luma)
        Log.w("FfDiag", "retouch eyes: light $before → $after")
        assertTrue("light $before → $after", after >= before + 8)
    }

    private fun assertUnchangedWhere(plain: Bitmap, retouched: Bitmap, what: String, where: (Int, Int) -> Boolean) {
        var checked = 0
        for (y in 0 until 400) for (x in 0 until 400) {
            if (!where(x, y)) continue
            checked++
            val a = plain.getPixel(x, y)
            val b = retouched.getPixel(x, y)
            assertTrue(
                "$what: ($x, $y) ${Integer.toHexString(a)} vs ${Integer.toHexString(b)}",
                abs(Color.red(a) - Color.red(b)) <= 1 && abs(Color.green(a) - Color.green(b)) <= 1 && abs(Color.blue(a) - Color.blue(b)) <= 1,
            )
        }
        assertTrue("$what: nothing checked", checked > 1000)
    }

    private fun mean(bitmap: Bitmap, where: (Int, Int) -> Boolean, value: (Int) -> Double): Double {
        var sum = 0.0
        var count = 0
        for (y in 0 until 400) for (x in 0 until 400) {
            if (!where(x, y)) continue
            sum += value(bitmap.getPixel(x, y))
            count++
        }
        assertTrue("no pixels", count > 20)
        return sum / count
    }

    private fun lumaVariance(bitmap: Bitmap, where: (Int, Int) -> Boolean): Double {
        val average = mean(bitmap, where, ::luma)
        return mean(bitmap, where) { (luma(it) - average) * (luma(it) - average) }
    }

    private fun luma(colour: Int): Double = 0.299 * Color.red(colour) + 0.587 * Color.green(colour) + 0.114 * Color.blue(colour)

    private fun max(colour: Int) = maxOf(Color.red(colour), Color.green(colour), Color.blue(colour))

    private fun min(colour: Int) = minOf(Color.red(colour), Color.green(colour), Color.blue(colour))

    private companion object {
        val SKIN = Color.rgb(224, 172, 140)
        val EYES = Color.rgb(120, 95, 85)
        val BROWS = Color.rgb(70, 50, 40)
        val LIPS = Color.rgb(190, 100, 100)
        val TEETH = Color.rgb(225, 205, 150)
        val BACKGROUND = Color.rgb(60, 90, 120)
    }
}
