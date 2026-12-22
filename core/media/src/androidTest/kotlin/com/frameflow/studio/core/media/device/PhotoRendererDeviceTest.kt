package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.LayerImage
import com.frameflow.studio.core.media.photo.PhotoExportException
import com.frameflow.studio.core.media.photo.PhotoExporter
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.PhotoFormat
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Renders real photo files through the photo pipeline and reads back what was written. The test
 * photo is 64×48 with a red top-left, green top-right, blue bottom-left and white bottom-right.
 */
@RunWith(AndroidJUnit4::class)
class PhotoRendererDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val exporter = PhotoExporter(context, BuiltInLutSource())

    private val quadrants: PhotoImage by lazy {
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        for (y in 0 until 48) for (x in 0 until 64) {
            val colour = when {
                x < 32 && y < 24 -> Color.RED
                y < 24 -> Color.GREEN
                x < 32 -> Color.BLUE
                else -> Color.WHITE
            }
            bitmap.setPixel(x, y, colour)
        }
        PhotoImage(write("quadrants.png", bitmap), 0, PixelSize(64, 48))
    }

    private val yellow: PhotoImage by lazy {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        PhotoImage(write("yellow.png", bitmap), 0, PixelSize(8, 8))
    }

    @Test
    fun identityExportKeepsTheQuadrants() {
        val out = export(spec())

        assertEquals(64 to 48, out.width to out.height)
        assertQuadrants(out, "red", "green", "blue", "white")
    }

    @Test
    fun quarterTurnMovesThemClockwise() {
        val out = export(spec(transform = ClipTransform(rotationDegrees = 90)), PixelSize(48, 64))

        assertEquals(48 to 64, out.width to out.height)
        assertQuadrants(out, "blue", "red", "white", "green")
    }

    @Test
    fun flipMirrors() {
        assertQuadrants(export(spec(transform = ClipTransform(flipHorizontal = true))), "green", "red", "white", "blue")
    }

    @Test
    fun cropKeepsTheRightHalf() {
        val out = export(spec(transform = ClipTransform(crop = CropRect(0.5f, 0f, 1f, 1f))), PixelSize(32, 48))

        assertEquals("green", out.colourAt(0.5f, 0.25f))
        assertEquals("white", out.colourAt(0.5f, 0.75f))
        assertEquals("green", out.colourAt(0.05f, 0.25f))
    }

    @Test
    fun exifRotationIsHonoured() {
        val turned = spec().copy(base = quadrants.copy(rotationDegrees = 90))
        val out = export(turned, PixelSize(48, 64))

        assertQuadrants(out, "blue", "red", "white", "green")
    }

    @Test
    fun smallerSizeScales() {
        val out = export(spec(), PixelSize(32, 24))

        assertEquals(32 to 24, out.width to out.height)
        assertQuadrants(out, "red", "green", "blue", "white")
    }

    @Test
    fun monoGradeIsGrey() {
        val out = export(spec(grade = ColorGrade(filter = FilterChoice.builtin("mono"))))

        for (x in listOf(0.25f, 0.75f)) for (y in listOf(0.25f, 0.75f)) {
            val pixel = out.getPixel((x * out.width).toInt(), (y * out.height).toInt())
            val channels = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            assertTrue("($x, $y) is $channels", channels.max() - channels.min() <= 3)
        }
    }

    @Test
    fun halfOpaqueYellowLayerBlends() {
        val layer = LayerImage(ImageLayer(id = "L1", assetId = "yellow", width = 0.5f, opacity = 0.5f), yellow)
        val out = export(spec().copy(layers = listOf(layer)))

        val pixel = out.getPixel((0.6f * 64).toInt(), (0.6f * 48).toInt())
        assertNear(listOf(255, 255, 128), listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)), 4)
        assertEquals("the layer does not reach the corners", "red", out.colourAt(0.05f, 0.05f))
    }

    @Test
    fun tiledExportMatchesOneTile() {
        val graded = spec(
            transform = ClipTransform(rotationDegrees = 90, crop = CropRect(0.1f, 0.05f, 0.9f, 0.95f)),
            grade = ColorGrade(adjustments = Adjustments(contrast = 0.4f, sharpness = 0.6f, vignette = 0.5f)),
        )
        val size = PixelSize(38, 58)
        val whole = export(graded, size)
        val tiled = try {
            exporter.maxTileSide = 24
            export(graded, size)
        } finally {
            exporter.maxTileSide = PhotoExporter.DEFAULT_TILE_SIDE
        }

        var worst = 0
        for (y in 0 until size.height) for (x in 0 until size.width) {
            val a = whole.getPixel(x, y)
            val b = tiled.getPixel(x, y)
            worst = maxOf(worst, abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
        }
        assertTrue("tiles differ from one texture by $worst", worst <= 2)
    }

    @Test
    fun jpegAndWebpDecodeAtTheirSize() {
        for (format in listOf(PhotoFormat.JPEG, PhotoFormat.WEBP)) {
            val file = File(context.cacheDir, "out.${format.extension}")
            runBlocking { exporter.export(spec(), PixelSize(64, 48), format, quality = 92, output = file) }
            val decoded = checkNotNull(BitmapFactory.decodeFile(file.path)) { "$format did not decode" }

            assertEquals("$format size", 64 to 48, decoded.width to decoded.height)
            val red = decoded.getPixel(16, 12)
            assertTrue("$format red is ${Integer.toHexString(red)}", Color.red(red) > 200 && Color.green(red) < 60 && Color.blue(red) < 60)
        }
        val bytes = checkNotNull(runBlocking { exporter.jpeg(spec(), maxSide = 32) }) { "No cover" }
        val cover = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(32 to 24, cover.width to cover.height)
    }

    @Test
    fun missingBaseFailsAndLeavesNoFile() {
        val missing = spec().copy(base = quadrants.copy(uri = Uri.fromFile(File(context.cacheDir, "gone.png")).toString()))
        val output = File(context.cacheDir, "missing.png").apply { writeText("old") }

        try {
            runBlocking { exporter.export(missing, PixelSize(64, 48), PhotoFormat.PNG, 100, output) }
            fail("The export should fail")
        } catch (e: PhotoExportException) {
            assertEquals(PhotoExportException.Reason.MEDIA_MISSING, e.reason)
        }
        assertFalse(output.exists())
    }

    private fun spec(transform: ClipTransform = ClipTransform(), grade: ColorGrade = ColorGrade()) =
        PhotoSpec(base = quadrants, transform = transform, grade = grade, layers = emptyList())

    private fun export(spec: PhotoSpec, size: PixelSize = PixelSize(64, 48)): Bitmap {
        val file = File(context.cacheDir, "photo-export.png")
        runBlocking { exporter.export(spec, size, PhotoFormat.PNG, quality = 100, output = file) }
        return checkNotNull(BitmapFactory.decodeFile(file.path)) { "The export did not decode" }
    }

    private fun assertQuadrants(out: Bitmap, topLeft: String, topRight: String, bottomLeft: String, bottomRight: String) {
        assertEquals("top-left", topLeft, out.colourAt(0.25f, 0.25f))
        assertEquals("top-right", topRight, out.colourAt(0.75f, 0.25f))
        assertEquals("bottom-left", bottomLeft, out.colourAt(0.25f, 0.75f))
        assertEquals("bottom-right", bottomRight, out.colourAt(0.75f, 0.75f))
    }

    private fun assertNear(expected: List<Int>, actual: List<Int>, tolerance: Int) {
        assertTrue("expected $expected ± $tolerance, got $actual", expected.zip(actual).all { (e, a) -> abs(e - a) <= tolerance })
    }

    private fun write(name: String, bitmap: Bitmap): String {
        val file = File(context.cacheDir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file).toString()
    }
}
