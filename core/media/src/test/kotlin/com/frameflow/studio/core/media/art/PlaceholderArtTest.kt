package com.frameflow.studio.core.media.art

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.ArtSize
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaceholderArtTest {
    @Test
    fun placeholdersDifferBySlot() {
        val one = PlaceholderArt.draw(1, ArtSize(270, 480))
        val two = PlaceholderArt.draw(2, ArtSize(270, 480))

        assertNotEquals(one.getPixel(27, 240), two.getPixel(27, 240))
        assertEquals(255, Color.alpha(one.getPixel(27, 240)), "placeholders are opaque")
    }

    @Test
    fun aPlaceholderIsTheAskedSize() {
        val wide = PlaceholderArt.draw(3, ArtSize(480, 270))

        assertEquals(480, wide.width)
        assertEquals(270, wide.height)
    }

    @Test
    fun theNumberIsDrawnInWhite() {
        val one = PlaceholderArt.draw(8, ArtSize(270, 480))
        val pixels = IntArray(one.width * one.height).also { one.getPixels(it, 0, one.width, 0, 0, one.width, one.height) }
        val middle = (one.height / 3 until 2 * one.height / 3).flatMap { y -> (0 until one.width).map { x -> pixels[y * one.width + x] } }

        assertEquals(true, middle.any { Color.red(it) > 240 && Color.green(it) > 240 && Color.blue(it) > 240 })
    }
}
