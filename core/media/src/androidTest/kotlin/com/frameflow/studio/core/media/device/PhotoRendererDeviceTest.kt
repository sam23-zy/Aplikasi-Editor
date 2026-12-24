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
import com.frameflow.studio.core.media.photo.PhotoRenderer
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.TextStyle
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
    private val exporter = PhotoExporter(context, BuiltInLutSource(), TextRenderer(SystemFonts))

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

    @Test
    fun borderIsDrawnInsideTheFrame() {
        val out = export(pictureSpec(TestMedia.twoColourPicture(context)).copy(border = PhotoBorder(width = 0.1f, colorArgb = Color.WHITE)), PICTURE_SIZE)

        assertEquals("the left band, a tenth of the shorter side wide", "white", out.colourAt(0.02f, 0.5f))
        assertEquals("the top band", "white", out.colourAt(0.5f, 0.02f))
        assertEquals("the right band", "white", out.colourAt(0.98f, 0.5f))
        assertEquals("inside it, the picture", "red", out.colourAt(0.25f, 0.5f))
        assertEquals("blue", out.colourAt(0.75f, 0.5f))
    }

    @Test
    fun textIsDrawnAboveLayers() {
        val blue = PhotoImage(write("blue.png", Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }), 0, PixelSize(8, 8))
        val layer = LayerImage(ImageLayer("L1", "blue", width = 0.6f), blue)
        val text = PhotoText("t1", "W", TextStyle(size = 0.4f, colorArgb = Color.WHITE, bold = true, shadowArgb = 0))
        val out = export(pictureSpec(TestMedia.twoColourPicture(context)).copy(layers = listOf(layer), texts = listOf(text)), PICTURE_SIZE)

        assertEquals("the layer is drawn", "blue", out.colourAt(0.25f, 0.5f))
        val window = (0.45f * out.height).toInt()..(0.55f * out.height).toInt() to (0.45f * out.width).toInt()..(0.55f * out.width).toInt()
        val white = window.first.any { y -> window.second.any { x -> out.getPixel(x, y).let { Color.red(it) > 200 && Color.green(it) > 200 && Color.blue(it) > 200 } } }
        assertTrue("the white W shows over the blue layer at the centre", white)
    }

    @Test
    fun blurSoftensThePhoto() {
        val sharp = export(pictureSpec(TestMedia.twoColourPicture(context)), PICTURE_SIZE)
        val blurred = export(pictureSpec(TestMedia.twoColourPicture(context)).copy(effects = listOf(EffectChoice(EffectKind.BLUR, 1f))), PICTURE_SIZE)

        val x = PICTURE_SIZE.width / 2 - 2
        val y = PICTURE_SIZE.height / 2
        assertEquals("red", sharp.colourAt(x.toFloat() / PICTURE_SIZE.width, 0.5f))
        val pixel = blurred.getPixel(x, y)
        assertTrue("red and blue mix by the edge: ${Integer.toHexString(pixel)}", Color.red(pixel) > 40 && Color.blue(pixel) > 40)
        assertEquals("far from the edge it stays", "red", blurred.colourAt(0.1f, 0.5f))
    }

    @Test
    fun perspectiveWarpsTheTopRow() {
        val line = TestMedia.linePicture(context)
        val out = export(pictureSpec(line).copy(perspective = Perspective(vertical = 1f)), PICTURE_SIZE)

        val top = (0 until out.width).map { out.getPixel(it, 0) }
        val rows = "top ${out.runsOfRow(0)}; middle ${out.runsOfRow(out.height / 2)}; bottom ${out.runsOfRow(out.height - 1)}"
        assertTrue("the top edge shows the middle 70%, without the line: $rows", top.none { Color.green(it) > 100 })
        assertEquals("the bottom edge shows the whole width: $rows", "green", out.colourAt(0.1f, 1f))
        assertEquals("red", out.colourAt(0.3f, 1f))
    }

    @Test
    fun aPictureDrawnThroughPassesStaysUpright() {
        // The first passes of a renderer are made as it draws: the picture must still reach the file, upright.
        val out = export(spec().copy(effects = listOf(EffectChoice(EffectKind.NOISE_REDUCTION, 0.2f))))

        assertQuadrants(out, "red", "green", "blue", "white")
    }

    @Test
    fun perspectiveLeavesNoEmptyCorner() {
        val out = export(pictureSpec(TestMedia.twoColourPicture(context)).copy(perspective = Perspective(vertical = -1f, horizontal = 1f)), PICTURE_SIZE)

        for ((corner, colour) in listOf((0f to 0f) to "red", (1f to 0f) to "blue", (0f to 1f) to "red", (1f to 1f) to "blue")) {
            val (x, y) = corner
            assertEquals("corner $corner", colour, out.colourAt(x, y))
            val pixel = out.getPixel((x * (out.width - 1)).toInt(), (y * (out.height - 1)).toInt())
            assertEquals("corner $corner is opaque", 255, Color.alpha(pixel))
        }
    }

    @Test
    fun effectsKeepTheSizesWithinTheirPasses() {
        val wide = PhotoImage(write("wide.png", Bitmap.createBitmap(5000, 50, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }), 0, PixelSize(5000, 50))
        val sizes = runBlocking { exporter.sizes(PhotoSpec(wide, ClipTransform(), ColorGrade(), emptyList(), effects = listOf(EffectChoice(EffectKind.FILM)))) }

        assertTrue("$sizes", sizes.all { maxOf(it.size.width, it.size.height) <= PhotoRenderer.PASS_MAX_SIDE })
    }

    /** [asset], a picture the size of the test videos, as a photo without edits. */
    private fun pictureSpec(asset: MediaAsset) =
        PhotoSpec(base = PhotoImage(asset.uri, 0, PixelSize(asset.width, asset.height)), transform = ClipTransform(), grade = ColorGrade(), layers = emptyList())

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

    /** Row [y]'s colours as runs, such as "red×30 green×4 red×286", for a failure message. */
    private fun Bitmap.runsOfRow(y: Int): String {
        val names = (0 until width).map { x -> colourAt((x + 0.5f) / width, (y + 0.5f) / height) }
        val runs = mutableListOf<Pair<String, Int>>()
        for (name in names) {
            val last = runs.lastOrNull()
            if (last?.first == name) runs[runs.lastIndex] = name to last.second + 1 else runs += name to 1
        }
        return runs.joinToString(" ") { (name, count) -> "$name×$count" }
    }

    private fun assertNear(expected: List<Int>, actual: List<Int>, tolerance: Int) {
        assertTrue("expected $expected ± $tolerance, got $actual", expected.zip(actual).all { (e, a) -> abs(e - a) <= tolerance })
    }

    private fun write(name: String, bitmap: Bitmap): String {
        val file = File(context.cacheDir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file).toString()
    }

    private companion object {
        val PICTURE_SIZE = PixelSize(TestMedia.WIDTH, TestMedia.HEIGHT)
    }
}
