package com.frameflow.studio.core.media.photo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CutoutPassTest {
    private fun CutoutPass.Affine.at(x: Float, y: Float) =
        floatArrayOf(origin[0] + x * xAxis[0] + y * yAxis[0], origin[1] + x * xAxis[1] + y * yAxis[1])

    private fun assertPoint(expected: FloatArray, actual: FloatArray, message: String) {
        assertEquals(expected[0], actual[0], 1e-5f, "$message: x of ${actual.toList()}")
        assertEquals(expected[1], actual[1], 1e-5f, "$message: y of ${actual.toList()}")
    }

    @Test
    fun aWiderPictureCoversByItsMiddle() {
        assertEquals(CropRect(0.25f, 0f, 0.75f, 1f), CutoutPass.coverCrop(pictureAspect = 2f, frameAspect = 1f))
    }

    @Test
    fun aTallerPictureCoversByItsMiddle() {
        assertEquals(CropRect(0f, 0.25f, 1f, 0.75f), CutoutPass.coverCrop(pictureAspect = 0.5f, frameAspect = 1f))
    }

    @Test
    fun theMaskIsReadThroughThePhotosFraming() {
        val transform = ClipTransform(rotationDegrees = 90, flipHorizontal = true, crop = CropRect(0.1f, 0.2f, 0.75f, 0.9f))
        val affine = CutoutPass.maskAffine(transform)

        for ((x, y) in listOf(0f to 0f, 1f to 1f, 0.3f to 0.8f, 0.9f to 0.1f)) {
            assertPoint(PhotoGeometry.storedPoint(0, transform, x, y), affine.at(x, y), "($x, $y)")
        }
    }

    @Test
    fun aBackgroundPhotoTurnedByItsFileCoversTheFrameUpright() {
        // Stored 300 × 600 and turned a quarter by its file: upright it is 600 × 300, twice as wide as the 1:1 frame.
        val image = PhotoImage("file:///back.jpg", 90, PixelSize(300, 600))
        val affine = CutoutPass.coverAffine(image, frameAspect = 1f)

        val expected = ClipTransform(crop = CropRect(0.25f, 0f, 0.75f, 1f))
        for ((x, y) in listOf(0f to 0f, 1f to 0f, 0.5f to 0.5f, 0f to 1f)) {
            assertPoint(PhotoGeometry.storedPoint(90, expected, x, y), affine.at(x, y), "($x, $y)")
        }
    }

    @Test
    fun theEdgeMovesTheCentreAndTheFeatherWidensIt() {
        assertEquals(0.5f, CutoutPass.centre(edge = 0f), 1e-6f)
        assertEquals(0.1f, CutoutPass.centre(edge = 1f), 1e-6f)
        assertEquals(0.05f, CutoutPass.halfWidth(feather = 0f), 1e-6f)
        assertEquals(0.3f, CutoutPass.halfWidth(feather = 1f), 1e-6f)
    }

    @Test
    fun theBlurReachesFourHundredthsOfTheShortSide() {
        assertEquals(40f, CutoutPass.blurRadius(amount = 1f, frame = PixelSize(2000, 1000)), 1e-4f)
        assertEquals(0f, CutoutPass.blurRadius(amount = 0f, frame = PixelSize(2000, 1000)), 1e-6f)
    }
}
