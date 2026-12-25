package com.frameflow.studio.core.media.photo

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.PhotoRetouch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RetouchMasksTest {
    /** An ellipse of [points] points round ([cx], [cy]) with radii [rx], [ry], as fractions of the upright photo. */
    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, points: Int = 32) = List(points) { i ->
        val angle = 2 * PI * i / points
        FacePoint(cx + rx * cos(angle).toFloat(), cy + ry * sin(angle).toFloat())
    }

    /** A face whose oval is centred on ([cx], [cy]) with radii [rx] across and [ry] down. */
    private fun face(cx: Float, cy: Float, rx: Float, ry: Float) = FaceShape(
        oval = ellipse(cx, cy, rx, ry),
        leftEye = ellipse(cx - 0.4f * rx, cy - 0.2f * ry, 0.15f * rx, 0.08f * ry, 12),
        rightEye = ellipse(cx + 0.4f * rx, cy - 0.2f * ry, 0.15f * rx, 0.08f * ry, 12),
        leftBrow = ellipse(cx - 0.4f * rx, cy - 0.35f * ry, 0.2f * rx, 0.03f * ry, 12),
        rightBrow = ellipse(cx + 0.4f * rx, cy - 0.35f * ry, 0.2f * rx, 0.03f * ry, 12),
        outerLips = ellipse(cx, cy + 0.45f * ry, 0.3f * rx, 0.12f * ry, 16),
        innerMouth = ellipse(cx, cy + 0.45f * ry, 0.22f * rx, 0.06f * ry, 16),
    )

    private fun Bitmap.at(x: Float, y: Float): Int = getPixel((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1))

    /** The centre of the skin channel's weight, as fractions of the masks. */
    private fun skinCentre(masks: Bitmap): FloatArray {
        var sum = 0.0
        var sumX = 0.0
        var sumY = 0.0
        for (y in 0 until masks.height) for (x in 0 until masks.width) {
            val skin = Color.red(masks.getPixel(x, y)).toDouble()
            sum += skin
            sumX += skin * (x + 0.5)
            sumY += skin * (y + 0.5)
        }
        assertTrue(sum > 0, "no skin")
        return floatArrayOf((sumX / sum / masks.width).toFloat(), (sumY / sum / masks.height).toFloat())
    }

    @Test
    fun skinExcludesEyesAndMouth() {
        val masks = RetouchMasks.draw(PhotoRetouch(listOf(face(0.5f, 0.5f, 0.25f, 0.33f))), ClipTransform(), PixelSize(1000, 1000))

        val cheek = masks.at(0.5f - 0.5f * 0.25f, 0.5f + 0.1f * 0.33f)
        assertTrue(Color.red(cheek) > 200 && Color.green(cheek) < 10 && Color.blue(cheek) < 10, "cheek ${Integer.toHexString(cheek)}")
        val eye = masks.at(0.5f - 0.4f * 0.25f, 0.5f - 0.2f * 0.33f)
        assertTrue(Color.red(eye) < 60 && Color.green(eye) > 200 && Color.blue(eye) < 10, "eye ${Integer.toHexString(eye)}")
        val mouth = masks.at(0.5f, 0.5f + 0.45f * 0.33f)
        assertTrue(Color.red(mouth) < 60 && Color.green(mouth) < 10 && Color.blue(mouth) > 200, "mouth ${Integer.toHexString(mouth)}")
        val brow = masks.at(0.5f + 0.4f * 0.25f, 0.5f - 0.35f * 0.33f)
        assertTrue(Color.red(brow) < 128, "brow ${Integer.toHexString(brow)}")
        val outside = masks.at(0.1f, 0.1f)
        assertEquals(0xFF000000.toInt(), outside, "outside ${Integer.toHexString(outside)}")
    }

    @Test
    fun masksFollowTheCrop() {
        val retouch = PhotoRetouch(listOf(face(0.75f, 0.5f, 0.1f, 0.3f)))

        val whole = skinCentre(RetouchMasks.draw(retouch, ClipTransform(), PixelSize(2000, 1000)))
        val rightHalf = skinCentre(RetouchMasks.draw(retouch, ClipTransform(crop = CropRect(0.5f, 0f, 1f, 1f)), PixelSize(1000, 1000)))

        assertEquals(0.75f, whole[0], 0.01f)
        assertEquals(0.5f, rightHalf[0], 0.01f)
        assertEquals(0.5f, rightHalf[1], 0.02f)
    }

    @Test
    fun masksFollowATurn() {
        val retouch = PhotoRetouch(listOf(face(0.75f, 0.5f, 0.1f, 0.3f)))

        // Turned a quarter clockwise, the 2000 × 1000 photo shows 1000 × 2000, and its right side goes down.
        val turned = skinCentre(RetouchMasks.draw(retouch, ClipTransform(rotationDegrees = 90), PixelSize(1000, 2000)))

        assertEquals(0.5f, turned[0], 0.02f)
        assertEquals(0.75f, turned[1], 0.01f)
    }

    @Test
    fun longSideIsCapped() {
        val retouch = PhotoRetouch(listOf(face(0.5f, 0.5f, 0.2f, 0.3f)))

        val wide = RetouchMasks.draw(retouch, ClipTransform(), PixelSize(4000, 3000))
        val tall = RetouchMasks.draw(retouch, ClipTransform(), PixelSize(3000, 4000))
        val small = RetouchMasks.draw(retouch, ClipTransform(), PixelSize(500, 300))

        assertEquals(PixelSize(1024, 768), PixelSize(wide.width, wide.height))
        assertEquals(PixelSize(768, 1024), PixelSize(tall.width, tall.height))
        assertEquals(PixelSize(500, 300), PixelSize(small.width, small.height))
        assertEquals(Bitmap.Config.ARGB_8888, wide.config)
    }

    @Test
    fun everyFaceGetsItsMasks() {
        val masks = RetouchMasks.draw(PhotoRetouch(listOf(face(0.25f, 0.5f, 0.1f, 0.2f), face(0.75f, 0.5f, 0.1f, 0.2f))), ClipTransform(), PixelSize(1000, 500))

        for (cx in listOf(0.25f, 0.75f)) {
            assertTrue(Color.red(masks.at(cx - 0.05f, 0.52f)) > 200, "cheek of the face at $cx")
            assertTrue(Color.green(masks.at(cx - 0.04f, 0.5f - 0.04f)) > 200, "eye of the face at $cx")
        }
        assertTrue(Color.red(masks.at(0.5f, 0.5f)) < 5, "between the faces")
    }
}
