package com.frameflow.studio.core.media.color

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPicturesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val pictures = MediaLookPictures(ApplicationProvider.getApplicationContext(), Dispatchers.Unconfined)

    /** A 200×100 PNG: red on the left half, blue on the right. */
    private fun halves(): PhotoImage {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawRect(0f, 0f, 100f, 100f, Paint().apply { color = Color.RED })
            drawRect(100f, 0f, 200f, 100f, Paint().apply { color = Color.BLUE })
        }
        val file = folder.newFile("halves.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return PhotoImage(Uri.fromFile(file).toString(), rotationDegrees = 0, storedSize = PixelSize(200, 100))
    }

    @Test
    fun theWholePhotoFitsTheSizeAsked() = runTest {
        val picture = checkNotNull(pictures.photo(halves(), ClipTransform(), maxPx = 96))
        assertEquals(96, picture.width)
        assertEquals(48, picture.height)
        assertEquals(Color.RED, picture.getPixel(10, 24))
        assertEquals(Color.BLUE, picture.getPixel(86, 24))
    }

    @Test
    fun theCropIsWhatItShows() = runTest {
        val rightHalf = ClipTransform(crop = CropRect(0.5f, 0f, 1f, 1f))
        val picture = checkNotNull(pictures.photo(halves(), rightHalf, maxPx = 96))
        assertEquals(96, picture.width)
        assertEquals(96, picture.height)
        assertEquals(Color.BLUE, picture.getPixel(4, 4))
        assertEquals(Color.BLUE, picture.getPixel(91, 91))
    }

    @Test
    fun aPhotoStandsUpright_andTurnsAndFlipsWithItsFrame() = runTest {
        // Stored sideways: turned a quarter clockwise, the red left half ends up on top.
        val sideways = halves().copy(rotationDegrees = 90)
        val upright = checkNotNull(pictures.photo(sideways, ClipTransform(), maxPx = 96))
        assertEquals(48, upright.width)
        assertEquals(96, upright.height)
        assertEquals(Color.RED, upright.getPixel(24, 10))
        assertEquals(Color.BLUE, upright.getPixel(24, 86))

        val flipped = checkNotNull(pictures.photo(sideways, ClipTransform(flipVertical = true), maxPx = 96))
        assertEquals(Color.BLUE, flipped.getPixel(24, 10))
    }

    @Test
    fun aSmallPictureIsNotEnlarged() = runTest {
        val picture = checkNotNull(pictures.photo(halves(), ClipTransform(), maxPx = 400))
        assertEquals(200, picture.width)
        assertEquals(100, picture.height)
    }

    @Test
    fun aPhotoThatCannotBeReadIsNull() = runTest {
        val missing = PhotoImage(Uri.fromFile(File(folder.root, "gone.png")).toString(), 0, PixelSize(200, 100))
        assertNull(pictures.photo(missing, ClipTransform(), maxPx = 96))
    }
}
