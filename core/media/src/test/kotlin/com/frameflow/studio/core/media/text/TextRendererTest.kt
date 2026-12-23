package com.frameflow.studio.core.media.text

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.TextStyle
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextRendererTest {
    private val renderer = TextRenderer(SystemFonts)

    private fun TextRenderer.draw(
        text: String,
        style: TextStyle = TextStyle(),
        width: Int = 1080,
        height: Int = 1920,
        scale: Float = 1f,
        visibleGraphemes: Int? = null,
    ): RenderedText = assertNotNull(render(text, style, width, height, scale, visibleGraphemes))

    private fun Bitmap.drawnPixels(): Int {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.count { Color.alpha(it) > 0 }
    }

    @Test
    fun blankTextDrawsNothing() {
        assertNull(renderer.render(" \n  ", TextStyle(), 1080, 1920, 1f, null))
        assertNull(renderer.render("", TextStyle(), 1080, 1920, 1f, null))
    }

    @Test
    fun sizeFollowsTheShorterSide() {
        val small = renderer.draw("Hello", TextStyle(size = 0.05f))
        val large = renderer.draw("Hello", TextStyle(size = 0.1f))

        assertEquals(2f, large.bitmap.height / small.bitmap.height.toFloat(), 0.15f)
        // A landscape frame with the same shorter side draws the same text.
        assertEquals(small.bitmap.height, renderer.draw("Hello", TextStyle(size = 0.05f), width = 1920, height = 1080).bitmap.height)
    }

    @Test
    fun longTextWrapsInsideTheFrame() {
        val one = renderer.draw("word")
        val many = renderer.draw(List(60) { "word" }.joinToString(" "))

        assertTrue(many.bitmap.width <= 1080, "${many.bitmap.width} px wide")
        assertTrue(many.bitmap.height > 4 * one.bitmap.height / 2, "it wraps onto several lines")
    }

    @Test
    fun typewriterHidesLettersWithoutMovingAnything() {
        val all = renderer.draw("Hello there")
        val some = renderer.draw("Hello there", visibleGraphemes = 3)
        val none = renderer.draw("Hello there", visibleGraphemes = 0)

        assertEquals(all.bitmap.width, some.bitmap.width)
        assertEquals(all.bitmap.height, some.bitmap.height)
        assertEquals(0, none.bitmap.drawnPixels(), "no letter, no shadow")
        assertTrue(some.bitmap.drawnPixels() in 1 until all.bitmap.drawnPixels())
    }

    @Test
    fun hugeTextIsDrawnSmallerAndSaysByHowMuch() {
        val rendered = renderer.draw("BIG TITLE", TextStyle(size = 0.4f), width = 2160, height = 3840, scale = 10f)

        assertTrue(rendered.bitmap.width <= TextRenderer.MAX_SIDE && rendered.bitmap.height <= TextRenderer.MAX_SIDE)
        assertTrue(rendered.bitmap.width.toLong() * rendered.bitmap.height <= TextRenderer.MAX_PIXELS)
        assertTrue(rendered.scale < 10f, "drawn at ${rendered.scale}")
    }

    @Test
    fun sameInputsReuseTheBitmap() {
        val first = renderer.draw("Hello")

        assertSame(first, renderer.draw("Hello"))
    }

    @Test
    fun coloursAreKeptStraightForTheGpu() {
        // Media3's overlay shader blends straight colours: half-white must stay white at half alpha.
        val style = TextStyle(colorArgb = 0, shadowArgb = 0, backgroundArgb = 0x80FFFFFF.toInt(), backgroundPadding = 1f)
        val bitmap = renderer.draw("MM", style, width = 640, height = 480).bitmap

        assertFalse(bitmap.isPremultiplied)
        val centre = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        assertEquals(0x80.toFloat(), Color.alpha(centre).toFloat(), 2f)
        assertEquals(0xFF, Color.red(centre))
        assertEquals(0xFF, Color.blue(centre))
    }

    @Test
    fun theStageGetsColoursACanvasCanDraw() {
        val style = TextStyle(colorArgb = 0x80FF0000.toInt(), shadowArgb = 0)
        val stage = renderer.render("MM", style, 640, 480, scale = 1f, visibleGraphemes = null, straight = false)!!.bitmap
        val overlay = renderer.render("MM", style, 640, 480, scale = 1f, visibleGraphemes = null)!!.bitmap

        assertTrue(stage.isPremultiplied)
        assertFalse(overlay.isPremultiplied)
        assertNotSame(stage, overlay)
        // A Canvas refuses straight colours; this one draws.
        val target = Bitmap.createBitmap(stage.width, stage.height, Bitmap.Config.ARGB_8888)
        Canvas(target).drawBitmap(stage, 0f, 0f, null)
        assertEquals(stage.getPixel(stage.width / 2, stage.height / 2), target.getPixel(target.width / 2, target.height / 2))
    }

    @Test
    fun blockHeightIsTheTextAndItsBackground() {
        val bare = renderer.draw("Hello")
        val boxed = renderer.draw("Hello", TextStyle(backgroundArgb = 0xFF000000.toInt(), backgroundPadding = 0.5f))

        assertTrue(bare.blockHeight < bare.bitmap.height, "the room for the shadow is not part of it")
        val paddingPx = 0.5f * 0.07f * 1080
        assertEquals(bare.blockHeight + 2 * paddingPx, boxed.blockHeight.toFloat(), 2f)
        assertTrue(boxed.blockHeight <= boxed.bitmap.height)
    }

    @Test
    fun missingFontsAreDrawnInSans() {
        val nothing = object : FontSource {
            override fun typeface(fontId: String): Typeface? = null
            override suspend fun warm(fontIds: Collection<String>) = Unit
        }

        val missing = TextRenderer(nothing).draw("Hello", TextStyle(fontId = TextStyle.font("gone")))

        assertTrue(missing.bitmap.sameAs(renderer.draw("Hello").bitmap))
    }
}
