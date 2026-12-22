package com.frameflow.studio.feature.editor.color

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.FilterChoice
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookThumbnailsTest {
    private fun solid(width: Int, height: Int, color: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun monoThumbnailIsGrey() {
        val grade = ColorGrade(filter = FilterChoice.builtin("mono"))
        val thumbnail = LookThumbnails.render(solid(40, 30, Color.rgb(200, 40, 20)), grade, BuiltInLooks.lut("mono"))
        val pixel = thumbnail.getPixel(20, 15)
        assertTrue("${Integer.toHexString(pixel)} is grey", abs(Color.red(pixel) - Color.green(pixel)) <= 1)
        assertTrue("${Integer.toHexString(pixel)} is grey", abs(Color.green(pixel) - Color.blue(pixel)) <= 1)
    }

    @Test
    fun currentAdjustmentsAreIncluded() {
        // Exposure +50 doubles the encoded value.
        val brighter = ColorGrade(adjustments = Adjustments(exposure = 0.5f))
        val thumbnail = LookThumbnails.render(solid(40, 30, Color.rgb(64, 64, 64)), brighter, null)
        assertEquals(128f, Color.red(thumbnail.getPixel(20, 15)).toFloat(), 2f)
    }

    @Test
    fun neverLargerThan96() {
        val large = LookThumbnails.render(solid(400, 200, Color.GRAY), ColorGrade(), null)
        assertEquals(96, large.width)
        assertEquals(48, large.height)

        val small = LookThumbnails.render(solid(50, 30, Color.GRAY), ColorGrade(), null)
        assertEquals(50, small.width)
        assertEquals(30, small.height)
    }

    @Test
    fun theSourceIsLeftAsItWas() {
        val source = solid(40, 30, Color.rgb(64, 64, 64))
        LookThumbnails.render(source, ColorGrade(adjustments = Adjustments(exposure = 1f)), null)
        assertEquals(Color.rgb(64, 64, 64), source.getPixel(20, 15))
        assertTrue(!source.isRecycled)
    }
}
