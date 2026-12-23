package com.frameflow.studio.core.media.text

import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import kotlin.math.cbrt
import kotlin.math.roundToLong
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class TextMotionTest {
    /** Code points stand in for graphemes on the JVM, where ICU is not available. */
    private val codePoints = GraphemeCounter { it.codePointCount(0, it.length) }

    private fun text(
        enter: TextEnter = TextEnter.NONE,
        exit: TextExit = TextExit.NONE,
        loop: TextLoop = TextLoop.NONE,
        text: String = "Hello",
        enterUs: Long = 1_000_000,
        exitUs: Long = 1_000_000,
    ) = TextClip(
        id = "t1",
        startUs = 2_000_000,
        durationUs = 4_000_000,
        text = text,
        animation = TextAnimation(enter = enter, enterUs = enterUs, exit = exit, exitUs = exitUs, loop = loop),
    )

    private fun TextClip.at(sinceStartUs: Long) = TextMotion.at(this, startUs + sinceStartUs, codePoints)

    @Test
    fun fadeInIsHalfAtTheCubicMidpoint() {
        val fade = text(enter = TextEnter.FADE)
        // out(a) = 1 − (1 − a)³ is ½ where a = 1 − ∛½.
        val midpointUs = ((1 - cbrt(0.5)) * 1_000_000).roundToLong()

        assertEquals(0f, fade.at(0).alpha, 1e-6f)
        assertEquals(0.5f, fade.at(midpointUs).alpha, 1e-3f)
        assertEquals(1f, fade.at(1_000_000).alpha, 1e-6f)
        assertEquals(1f, fade.at(2_000_000).alpha, 1e-6f)
    }

    @Test
    fun slideUpStartsBelow() {
        val slide = text(enter = TextEnter.SLIDE_UP)

        val first = slide.at(0)
        assertEquals(0.12f, first.offsetY, 1e-6f)
        assertEquals(0f, first.offsetX, 1e-6f)
        assertEquals(0f, first.alpha, 1e-6f)
        assertTrue(slide.at(500_000).offsetY in 0f..0.12f)
        assertEquals(0f, slide.at(1_000_000).offsetY, 1e-6f)
        // The other slides come from above, the right and the left.
        assertEquals(-0.12f, text(enter = TextEnter.SLIDE_DOWN).at(0).offsetY, 1e-6f)
        assertEquals(0.12f, text(enter = TextEnter.SLIDE_LEFT).at(0).offsetX, 1e-6f)
        assertEquals(-0.12f, text(enter = TextEnter.SLIDE_RIGHT).at(0).offsetX, 1e-6f)
    }

    @Test
    fun popOvershootsByAboutTenPercent() {
        val pop = text(enter = TextEnter.POP)
        val scales = (0..100).map { pop.at(it * 10_000L).scale }

        assertEquals(0f, scales.first(), 1e-6f)
        assertEquals(1.1f, scales.max(), 0.005f)
        assertEquals(1f, scales.last(), 1e-6f)
        // Fully visible a third of the way in.
        assertEquals(1f, pop.at(340_000).alpha, 1e-6f)
    }

    @Test
    fun typewriterRevealsWholeGraphemes() {
        val typed = text(enter = TextEnter.TYPEWRITER, text = "abcd")

        assertEquals(0, typed.at(0).visibleGraphemes)
        assertEquals(1, typed.at(1).visibleGraphemes)
        assertEquals(2, typed.at(500_000).visibleGraphemes)
        assertEquals(3, typed.at(500_001).visibleGraphemes)
        assertEquals(4, typed.at(1_000_000).visibleGraphemes)
        assertEquals(4, typed.at(3_000_000).visibleGraphemes)
        assertEquals(1f, typed.at(0).alpha, 1e-6f)
        // An emoji is one code point, so one step; the counter decides what a grapheme is.
        assertEquals(1, text(enter = TextEnter.TYPEWRITER, text = "😀😀").at(500_000).visibleGraphemes)
    }

    @Test
    fun exitZoomGrows() {
        val zoom = text(exit = TextExit.ZOOM)

        assertEquals(1f, zoom.at(3_000_000).scale, 1e-6f)
        assertTrue(zoom.at(3_500_000).scale in 1f..1.6f)
        assertEquals(1.6f, zoom.at(4_000_000).scale, 1e-4f)
        assertEquals(0f, zoom.at(4_000_000).alpha, 1e-6f)
        // Slides leave toward their named direction.
        assertEquals(-0.12f, text(exit = TextExit.SLIDE_UP).at(4_000_000).offsetY, 1e-6f)
        assertEquals(-0.12f, text(exit = TextExit.SLIDE_LEFT).at(4_000_000).offsetX, 1e-6f)
    }

    @Test
    fun blinkDims() {
        val blink = text(loop = TextLoop.BLINK)

        assertEquals(1f, blink.at(300_000).alpha, 1e-6f)
        assertEquals(0.15f, blink.at(700_000).alpha, 1e-6f)
        assertEquals(1f, blink.at(1_100_000).alpha, 1e-6f)
    }

    @Test
    fun loopsMoveWhileTheTextShows() {
        assertEquals(1.06f, text(loop = TextLoop.PULSE).at(300_000).scale, 1e-4f)
        assertEquals(4f, text(loop = TextLoop.WIGGLE).at(150_000).rotationDegrees, 1e-3f)
        assertEquals(0.015f, text(loop = TextLoop.FLOAT).at(500_000).offsetY, 1e-5f)
    }

    @Test
    fun noAnimationIsStill() {
        val still = text()

        for (sinceStartUs in listOf(0L, 1_000_000L, 3_999_999L)) {
            assertEquals(TextFrame(alpha = 1f, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDegrees = 0f, visibleGraphemes = null), still.at(sinceStartUs))
        }
    }

    @Test
    fun maxScaleCoversEveryFrame() {
        // Items short enough for the way in and the way out to overlap: at 1.28 s a popping title
        // is near its peak while a zooming exit is near its largest.
        for (durationUs in listOf(600_000L, 1_280_000L, 3_000_000L)) {
            for (enter in TextEnter.entries) for (exit in TextExit.entries) for (loop in TextLoop.entries) {
                val item = text(enter = enter, exit = exit, loop = loop, enterUs = 2_000_000, exitUs = 2_000_000).copy(durationUs = durationUs)
                val max = TextMotion.maxScale(item.animation)
                for (frame in 0 until 200) {
                    val scale = item.at(frame * durationUs / 200).scale
                    assertTrue(scale <= max + 1e-5f, "$durationUs µs, $enter, $exit, $loop: $scale at frame $frame is over $max")
                }
            }
        }
    }
}
