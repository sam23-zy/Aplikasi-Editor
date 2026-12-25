package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExporter
import com.frameflow.studio.core.media.photo.PhotoRenderer
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.graphics.Canvas as Drawing

/**
 * The heaviest photo the cut-out and retouch tools save: 4096 × 3072 (12 megapixels, the most a
 * photo drawn through the passes is saved at), its background blurred behind the cut-out subject
 * and every retouch strength at work, saved as a JPEG. How long it takes is logged; the file must
 * decode at full size within the time a person would wait.
 */
@RunWith(AndroidJUnit4::class)
class BigPhotoDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "big-photo-test")
    private val locator = MediaLocator(
        MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
    )
    private val exporter = PhotoExporter(context, BuiltInLutSource(), TextRenderer(SystemFonts))

    /** The face, as fractions of the photo, drawn and found the same way. */
    private val oval = FaceOval(0.5f, 0.45f, 0.16f, 0.27f)

    @After
    fun clear() {
        root.deleteRecursively()
    }

    @Test
    fun aBigCutOutRetouchedPhotoSavesInTime() {
        val photo = write("big.png", WIDTH, HEIGHT) { drawing, paint ->
            drawing.drawColor(Color.rgb(40, 90, 160))
            paint.color = Color.rgb(222, 170, 140)
            drawing.drawOval(oval.rect(WIDTH, HEIGHT), paint)
        }
        writeMask()
        val document = ProjectDocument(
            id = PROJECT,
            name = "Big photo",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio(4, 3), ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(MediaAsset(id = "big", uri = photo, kind = MediaKind.IMAGE, displayName = "big.png", mimeType = "image/png", width = WIDTH, height = HEIGHT)),
            photo = PhotoEdit(
                cutout = PhotoCutout(OwnedMedia.projectUri(MASK), background = CutoutBackground.Blur(0.6f)),
                retouch = PhotoRetouch(listOf(face()), smooth = 0.6f, even = 0.5f, eyes = 0.5f, teeth = 0.5f),
            ),
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        val spec = checkNotNull(PhotoSpec.of(document) { locator.uriOf(it, PROJECT) })
        val output = File(root, "big.jpg")

        val started = SystemClock.elapsedRealtime()
        runBlocking { exporter.export(spec, PixelSize(WIDTH, HEIGHT), PhotoFormat.JPEG, quality = 95, output = output) }
        val tookMs = SystemClock.elapsedRealtime() - started

        Log.w("FfDiag", "photo $WIDTH × $HEIGHT with a blurred cut-out background and a retouch saved in $tookMs ms (${output.length()} bytes)")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(output.path, bounds)
        assertEquals("width", WIDTH, bounds.outWidth)
        assertEquals("height", HEIGHT, bounds.outHeight)
        assertTrue("took $tookMs ms", tookMs <= LIMIT_MS)
    }

    /** The cut-out's mask: white where the face is, upright, the photo's size. */
    private fun writeMask() {
        val file = File(locator.projectMediaDir(PROJECT), MASK)
        draw(WIDTH, HEIGHT) { drawing, paint ->
            drawing.drawColor(Color.BLACK)
            paint.color = Color.WHITE
            drawing.drawOval(oval.rect(WIDTH, HEIGHT), paint)
        }.let { mask ->
            try {
                file.outputStream().use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                mask.recycle()
            }
        }
    }

    private fun write(name: String, width: Int, height: Int, content: (Drawing, Paint) -> Unit): String {
        val file = File(root.apply { mkdirs() }, name)
        val bitmap = draw(width, height, content)
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return Uri.fromFile(file).toString()
    }

    private fun draw(width: Int, height: Int, content: (Drawing, Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { content(Drawing(it), Paint(Paint.ANTI_ALIAS_FLAG)) }

    /** A face whose every part lies inside [oval], as found faces are shaped. */
    private fun face(): FaceShape {
        fun part(cx: Float, cy: Float, rx: Float, ry: Float, count: Int) =
            FaceOval(oval.cx + cx * oval.rx, oval.cy + cy * oval.ry, rx * oval.rx, ry * oval.ry).points(count)
        return FaceShape(
            oval = oval.points(32),
            leftEye = part(-0.4f, -0.2f, 0.15f, 0.08f, 16),
            rightEye = part(0.4f, -0.2f, 0.15f, 0.08f, 16),
            leftBrow = part(-0.4f, -0.35f, 0.2f, 0.03f, 12),
            rightBrow = part(0.4f, -0.35f, 0.2f, 0.03f, 12),
            outerLips = part(0f, 0.45f, 0.3f, 0.12f, 16),
            innerMouth = part(0f, 0.45f, 0.22f, 0.06f, 16),
        )
    }

    /** An ellipse round ([cx], [cy]) with radii [rx], [ry], as fractions of the photo. */
    private data class FaceOval(val cx: Float, val cy: Float, val rx: Float, val ry: Float) {
        fun points(count: Int) = List(count) { i ->
            val angle = 2 * PI * i / count
            FacePoint(cx + rx * cos(angle).toFloat(), cy + ry * sin(angle).toFloat())
        }

        fun rect(width: Int, height: Int) = RectF((cx - rx) * width, (cy - ry) * height, (cx + rx) * width, (cy + ry) * height)
    }

    private companion object {
        const val PROJECT = "big-photo-project"
        const val MASK = "cutout-big.png"
        const val WIDTH = PhotoRenderer.PASS_MAX_SIDE
        const val HEIGHT = WIDTH * 3 / 4

        /** Longer than a person would wait without a reason; the emulator draws on the CI machine's CPU. */
        const val LIMIT_MS = 60_000L
    }
}
