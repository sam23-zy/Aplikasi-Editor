package com.frameflow.studio.feature.editor.overlay

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import kotlin.test.assertEquals
import kotlin.test.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayStillTest {
    @Test
    fun keyedStillHidesTheKeyColour() {
        val picture = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, ChromaKey.DEFAULT_COLOR)
            setPixel(1, 0, Color.RED)
        }

        val keyed = keyedAndMasked(picture, ChromaKey(), mask = null)

        assertEquals(0, Color.alpha(keyed.getPixel(0, 0)), "the key colour is gone")
        assertEquals(255, Color.alpha(keyed.getPixel(1, 0)), "red stays")
        assertEquals(Color.RED, picture.getPixel(1, 0), "the picture itself is left as it was")
    }

    @Test
    fun maskedStillHidesOutsideTheMask() {
        val picture = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

        val masked = keyedAndMasked(picture, key = null, mask = LayerMask(MaskShape.CIRCLE, width = 0.5f, height = 0.5f, feather = 0f))

        assertEquals(255, Color.alpha(masked.getPixel(20, 20)), "the centre is inside")
        assertEquals(0, Color.alpha(masked.getPixel(1, 1)), "a corner is outside")
    }

    @Test
    fun withoutKeyOrMaskThePictureIsShownAsItIs() {
        val picture = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

        assertSame(picture, keyedAndMasked(picture, key = null, mask = null))
    }
}
