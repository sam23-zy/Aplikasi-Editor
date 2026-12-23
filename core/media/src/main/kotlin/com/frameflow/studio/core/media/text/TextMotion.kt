package com.frameflow.studio.core.media.text

import android.icu.text.BreakIterator
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

/**
 * How a title shows at one moment, on top of its placement: its opacity, how far it is moved (in
 * fractions of the frame's width and height, down and right positive), its scale, its clockwise
 * turn, and how many of its graphemes the typewriter has shown (null: all of them).
 */
data class TextFrame(
    val alpha: Float,
    val offsetX: Float,
    val offsetY: Float,
    val scale: Float,
    val rotationDegrees: Float,
    val visibleGraphemes: Int?,
)

/** Counts what a reader sees as single characters, so a typewriter never shows half of one. */
fun interface GraphemeCounter {
    fun count(text: String): Int

    companion object {
        /** Grapheme clusters as ICU finds them: an emoji with its modifiers, a letter with its accents. */
        val Icu = GraphemeCounter { text ->
            val graphemes = BreakIterator.getCharacterInstance().apply { setText(text) }
            var count = 0
            while (graphemes.next() != BreakIterator.DONE) count++
            count
        }
    }
}

/**
 * The motion of titles: a way in over [TextAnimation.enterUs], a way out over
 * [TextAnimation.exitUs] and a loop while it shows. Each is eased: `out(x) = 1 − (1 − x)³`, and
 * pops overshoot with `backOut`. When the way in and the way out overlap, both apply.
 */
object TextMotion {
    /** How far slides travel, as a fraction of the frame. */
    private const val SLIDE = 0.12
    private const val C1 = 1.70158
    private const val C3 = C1 + 1

    /** The largest [backOut] gets, where its slope is zero: about 1.1. */
    private val BACK_OUT_PEAK: Double = (-2 * C1 / (3 * C3)).let { u -> 1 + C3 * u * u * u + C1 * u * u }

    /** [item] at composition time [timeUs]; [graphemes] counts its characters for a typewriter. */
    fun at(item: TextClip, timeUs: Long, graphemes: GraphemeCounter = GraphemeCounter.Icu): TextFrame {
        val animation = item.animation
        val sinceStartUs = (timeUs - item.startUs).coerceIn(0, item.durationUs)
        var alpha = 1.0
        var dx = 0.0
        var dy = 0.0
        var scale = 1.0
        var rotation = 0.0
        var visible: Int? = null

        val a = fraction(sinceStartUs, animation.enterUs)
        when (animation.enter) {
            TextEnter.NONE -> Unit
            TextEnter.FADE -> alpha *= out(a)
            TextEnter.SLIDE_UP -> {
                dy += SLIDE * (1 - out(a))
                alpha *= out(a)
            }
            TextEnter.SLIDE_DOWN -> {
                dy -= SLIDE * (1 - out(a))
                alpha *= out(a)
            }
            TextEnter.SLIDE_LEFT -> {
                dx += SLIDE * (1 - out(a))
                alpha *= out(a)
            }
            TextEnter.SLIDE_RIGHT -> {
                dx -= SLIDE * (1 - out(a))
                alpha *= out(a)
            }
            TextEnter.POP -> {
                scale *= backOut(a)
                alpha *= min(1.0, 3 * a)
            }
            TextEnter.ZOOM -> {
                scale *= 0.4 + 0.6 * out(a)
                alpha *= out(a)
            }
            TextEnter.TYPEWRITER -> visible = ceil(a * graphemes.count(item.text)).toInt()
        }

        val b = fraction(item.durationUs - sinceStartUs, animation.exitUs)
        when (animation.exit) {
            TextExit.NONE -> Unit
            TextExit.FADE -> alpha *= out(b)
            TextExit.SLIDE_UP -> {
                dy -= SLIDE * (1 - out(b))
                alpha *= out(b)
            }
            TextExit.SLIDE_DOWN -> {
                dy += SLIDE * (1 - out(b))
                alpha *= out(b)
            }
            TextExit.SLIDE_LEFT -> {
                dx -= SLIDE * (1 - out(b))
                alpha *= out(b)
            }
            TextExit.SLIDE_RIGHT -> {
                dx += SLIDE * (1 - out(b))
                alpha *= out(b)
            }
            TextExit.POP -> {
                scale *= backOut(b)
                alpha *= min(1.0, 3 * b)
            }
            TextExit.ZOOM -> {
                scale *= 1 + 0.6 * (1 - out(b))
                alpha *= out(b)
            }
        }

        val seconds = sinceStartUs / 1_000_000.0
        when (animation.loop) {
            TextLoop.NONE -> Unit
            TextLoop.PULSE -> scale *= 1 + 0.06 * sin(2 * PI * seconds / 1.2)
            TextLoop.WIGGLE -> rotation += 4 * sin(2 * PI * seconds / 0.6)
            TextLoop.FLOAT -> dy += 0.015 * sin(2 * PI * seconds / 2)
            TextLoop.BLINK -> if (sinceStartUs % 1_000_000 >= 600_000) alpha *= 0.15
        }
        return TextFrame(alpha.toFloat(), dx.toFloat(), dy.toFloat(), scale.toFloat(), rotation.toFloat(), visible)
    }

    /**
     * The largest scale [animation] reaches, so a title can be drawn once that large and only ever
     * shrunk: the way in's largest, times the way out's (they can overlap), times the pulse's.
     */
    fun maxScale(animation: TextAnimation): Float {
        val enter = if (animation.enter == TextEnter.POP) BACK_OUT_PEAK else 1.0
        val exit = when (animation.exit) {
            TextExit.POP -> BACK_OUT_PEAK
            TextExit.ZOOM -> 1.6
            else -> 1.0
        }
        val loop = if (animation.loop == TextLoop.PULSE) 1.06 else 1.0
        return (enter * exit * loop).toFloat()
    }

    private fun fraction(us: Long, overUs: Long): Double = (us.toDouble() / overUs.coerceAtLeast(1)).coerceIn(0.0, 1.0)

    private fun out(x: Double): Double = 1 - (1 - x) * (1 - x) * (1 - x)

    private fun backOut(x: Double): Double {
        val u = x - 1
        return 1 + C3 * u * u * u + C1 * u * u
    }
}
