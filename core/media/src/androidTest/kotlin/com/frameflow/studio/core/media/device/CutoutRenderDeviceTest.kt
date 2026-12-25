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
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExporter
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Photos cut out by a mask in the project's folder, saved through the photo pipeline and read
 * back. The photo is 200×100: red on the left half, a blue-and-white checker of 4-pixel squares on
 * the right; the mask covers the left half.
 */
@RunWith(AndroidJUnit4::class)
class CutoutRenderDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "cutout-render-test")
    private val locator = MediaLocator(
        MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
    )
    private val exporter = PhotoExporter(context, BuiltInLutSource(), TextRenderer(SystemFonts))
    private val size = PixelSize(200, 100)

    @After
    fun clear() {
        root.deleteRecursively()
    }

    private val photo: MediaAsset by lazy {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        for (y in 0 until 100) for (x in 0 until 200) bitmap.setPixel(x, y, pictureColour(x, y))
        asset("photo", write("photo.png", bitmap), 200, 100)
    }

    private fun pictureColour(x: Int, y: Int): Int = when {
        x < 100 -> Color.RED
        (x / 4 + y / 4) % 2 == 0 -> Color.BLUE
        else -> Color.WHITE
    }

    /** The mask, upright: white where [subject] is true. */
    private fun writeMask(width: Int, height: Int, subject: (Int, Int) -> Boolean) {
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) for (x in 0 until width) mask.setPixel(x, y, if (subject(x, y)) Color.WHITE else Color.BLACK)
        File(locator.projectMediaDir(PROJECT), MASK).outputStream().use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun asset(id: String, uri: String, width: Int, height: Int, rotation: Int = 0) =
        MediaAsset(id = id, uri = uri, kind = MediaKind.IMAGE, displayName = "$id.png", mimeType = "image/png", width = width, height = height, rotationDegrees = rotation)

    private fun spec(
        background: CutoutBackground?,
        base: MediaAsset = photo,
        transform: ClipTransform = ClipTransform(),
        effects: List<EffectChoice> = emptyList(),
        others: List<MediaAsset> = emptyList(),
    ): PhotoSpec {
        if (background != null && !File(locator.projectMediaDir(PROJECT), MASK).exists()) writeMask(200, 100) { x, _ -> x < 100 }
        val document = ProjectDocument(
            id = PROJECT,
            name = "Cut out",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(base) + others,
            photo = PhotoEdit(
                transform = transform,
                effects = effects,
                cutout = background?.let { PhotoCutout(OwnedMedia.projectUri(MASK), background = it) },
            ),
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        return checkNotNull(PhotoSpec.of(document) { locator.uriOf(it, PROJECT) })
    }

    private fun export(spec: PhotoSpec, format: PhotoFormat = PhotoFormat.PNG, at: PixelSize = size): Bitmap {
        val file = File(root.apply { mkdirs() }, "export.${format.name.lowercase()}")
        runBlocking { exporter.export(spec, at, format, quality = 100, output = file) }
        return checkNotNull(BitmapFactory.decodeFile(file.path)) { "The export did not decode" }
    }

    @Test
    fun aTransparentPngKeepsItsAlpha() {
        val out = export(spec(CutoutBackground.None))

        val subject = out.getPixel(50, 50)
        assertEquals("subject alpha", 255, Color.alpha(subject))
        assertNear("subject", Color.RED, subject)
        assertEquals("background alpha", 0, Color.alpha(out.getPixel(150, 50)))
    }

    @Test
    fun aColourBackgroundFillsOnlyOutsideTheSubject() {
        val out = export(spec(CutoutBackground.Colour(0xFFFFFFFF)))

        assertNear("outside", Color.WHITE, out.getPixel(150, 50))
        assertNear("subject", Color.RED, out.getPixel(50, 50))
        assertEquals(255, Color.alpha(out.getPixel(150, 50)))
    }

    @Test
    fun blurChangesOnlyTheBackground() {
        val plain = export(spec(background = null))
        val blurred = export(spec(CutoutBackground.Blur(1f)))

        for (y in 0 until 100) for (x in 0..90) {
            val a = plain.getPixel(x, y)
            val b = blurred.getPixel(x, y)
            assertTrue(
                "($x, $y) ${Integer.toHexString(a)} vs ${Integer.toHexString(b)}",
                abs(Color.red(a) - Color.red(b)) <= 2 && abs(Color.green(a) - Color.green(b)) <= 2 && abs(Color.blue(a) - Color.blue(b)) <= 2,
            )
        }
        val before = variance(plain, 110 until 200)
        val after = variance(blurred, 110 until 200)
        Log.w("FfDiag", "cut-out blur: checker variance $before before, $after after")
        assertTrue("variance $before → $after", after <= before / 2)
    }

    @Test
    fun aPhotoBackgroundShowsBehindTheSubject() {
        val green = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val behind = asset("behind", write("behind.png", green), 300, 300)

        val out = export(spec(CutoutBackground.Photo("behind"), others = listOf(behind)))

        assertNear("outside", Color.GREEN, out.getPixel(150, 50))
        assertNear("corner", Color.GREEN, out.getPixel(199, 99))
        assertNear("subject", Color.RED, out.getPixel(50, 50))
    }

    @Test
    fun aJpegOfATransparentCutoutIsWhiteOutside() {
        val out = export(spec(CutoutBackground.None), PhotoFormat.JPEG)

        val outside = out.getPixel(150, 50)
        val subject = out.getPixel(50, 50)
        assertTrue("outside ${Integer.toHexString(outside)}", Color.red(outside) > 240 && Color.green(outside) > 240 && Color.blue(outside) > 240)
        assertTrue("subject ${Integer.toHexString(subject)}", Color.red(subject) > 200 && Color.green(subject) < 60 && Color.blue(subject) < 60)
    }

    @Test
    fun effectsKeepTransparency() {
        for (kind in EffectKind.entries) {
            val out = export(spec(CutoutBackground.None, effects = listOf(EffectChoice(kind, 0.5f))))

            assertTrue("$kind: alpha ${Color.alpha(out.getPixel(150, 50))}", Color.alpha(out.getPixel(150, 50)) <= 1)
            assertTrue("$kind: the subject stays", Color.alpha(out.getPixel(50, 50)) >= 250)
        }
    }

    @Test
    fun maskLinesUpWithATurnedCroppedPhoto() {
        // Upright, the subject is a box off the centre in both directions: (0..59, 0..69) of 200×100.
        val inSubject = { x: Int, y: Int -> x < 60 && y < 70 }
        writeMask(200, 100, inSubject)
        // Stored sideways: turning the stored picture a quarter clockwise shows it upright.
        val stored = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888)
        for (sy in 0 until 200) for (sx in 0 until 100) {
            val x = 199 - sy
            val y = sx
            stored.setPixel(sx, sy, if (inSubject(x, y)) Color.RED else pictureColour(100 + x / 2, y))
        }
        val sideways = asset("sideways", write("sideways.png", stored), 100, 200, rotation = 90)
        val transform = ClipTransform(rotationDegrees = 90, flipHorizontal = true, crop = CropRect(0f, 0f, 0.75f, 1f))
        val frame = PixelSize(75, 200)

        val plain = export(spec(background = null, base = sideways, transform = transform), at = frame)
        val cut = export(spec(CutoutBackground.None, base = sideways, transform = transform), at = frame)

        val red = Array(frame.height) { y -> BooleanArray(frame.width) { x -> plain.getPixel(x, y).let { Color.red(it) > 200 && Color.green(it) < 60 && Color.blue(it) < 60 } } }
        var subject = 0
        for (y in 0 until frame.height) for (x in 0 until frame.width) {
            if (red[y][x]) subject++
            val edge = (-1..1).any { dy -> (-1..1).any { dx -> red.getOrNull(y + dy)?.getOrNull(x + dx)?.let { it != red[y][x] } ?: false } }
            if (edge) continue
            val opaque = Color.alpha(cut.getPixel(x, y)) > 128
            assertEquals("($x, $y): red ${red[y][x]}, opaque $opaque", red[y][x], opaque)
        }
        assertTrue("the subject shows: $subject pixels", subject > 1000)
    }

    private fun assertNear(what: String, expected: Int, actual: Int) {
        assertTrue(
            "$what: ${Integer.toHexString(actual)}, not ${Integer.toHexString(expected)}",
            Color.alpha(actual) == 255 &&
                abs(Color.red(expected) - Color.red(actual)) <= 3 &&
                abs(Color.green(expected) - Color.green(actual)) <= 3 &&
                abs(Color.blue(expected) - Color.blue(actual)) <= 3,
        )
    }

    /** The variance of the grey level over [columns] of every row. */
    private fun variance(bitmap: Bitmap, columns: IntRange): Double {
        val levels = (0 until bitmap.height).flatMap { y -> columns.map { x -> bitmap.getPixel(x, y).let { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3.0 } } }
        val mean = levels.average()
        return levels.sumOf { (it - mean) * (it - mean) } / levels.size
    }

    private fun write(name: String, bitmap: Bitmap): String {
        val file = File(root.apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file).toString()
    }

    private companion object {
        const val PROJECT = "cutout-project"
        const val MASK = "cutout-test.png"
    }
}
