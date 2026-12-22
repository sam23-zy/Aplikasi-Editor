package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.TransitionKind
import kotlin.math.abs

/**
 * How a layer looks at one moment of a transition: its opacity; its move as fractions of the frame
 * (+y down); its scale and clockwise turn; the part a [wipe] or a [circle] (a radius in half
 * diagonals) leaves visible; how far it has dipped to [dipArgb]; and how much blur and glitch.
 */
data class LayerLook(
    val alpha: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val wipe: Wipe? = null,
    val circle: Float? = null,
    val dipArgb: Int = 0,
    val dip: Float = 0f,
    val blur: Float = 0f,
    val glitch: Float = 0f,
)

enum class WipeDirection { LEFT, RIGHT, UP, DOWN }

/**
 * The visible part of a wiped layer: LEFT shows x ≥ 1 − [edge], RIGHT x ≤ edge, UP y ≥ 1 − edge
 * and DOWN y ≤ edge, as fractions of the frame.
 */
data class Wipe(val direction: WipeDirection, val edge: Float)

/** The motion of every transition: the clip coming in on the transition layer, the clip going out beneath it. */
object TransitionMotion {

    /** How far through [window] the timeline time [timeUs] is, from 0 to 1. */
    fun progress(window: TransitionWindow, timeUs: Long): Float {
        if (window.durationUs <= 0) return 1f
        return ((timeUs - window.startUs).toDouble() / window.durationUs).toFloat().coerceIn(0f, 1f)
    }

    /** How a piece taking part in [window] looks at timeline time [timeUs]; before the window it is untouched. */
    fun look(window: TransitionWindow, timeUs: Long): LayerLook {
        val p = progress(window, timeUs)
        return if (window.incoming) incoming(window.kind, p) else outgoing(window.kind, p)
    }

    /** The clip coming in, [p] of the way through; fully in at 1. */
    fun incoming(kind: TransitionKind, p: Float): LayerLook {
        val e = ease(p)
        val rest = 1f - e
        return when (kind) {
            TransitionKind.DISSOLVE -> LayerLook(alpha = e)
            TransitionKind.DIP_BLACK, TransitionKind.DIP_WHITE -> if (e >= 0.5f) dipped(kind, 2f * rest) else LayerLook(alpha = 0f)
            TransitionKind.SLIDE_LEFT, TransitionKind.PUSH_LEFT -> LayerLook(offsetX = rest)
            TransitionKind.SLIDE_RIGHT, TransitionKind.PUSH_RIGHT -> LayerLook(offsetX = 0f - rest)
            TransitionKind.SLIDE_UP, TransitionKind.PUSH_UP -> LayerLook(offsetY = rest)
            TransitionKind.SLIDE_DOWN, TransitionKind.PUSH_DOWN -> LayerLook(offsetY = 0f - rest)
            TransitionKind.ZOOM_IN -> LayerLook(alpha = e, scale = 1f - 0.4f * rest)
            TransitionKind.ZOOM_OUT -> LayerLook(alpha = e, scale = 1f + 0.4f * rest)
            TransitionKind.SPIN -> LayerLook(alpha = minOf(1f, 2f * e), scale = maxOf(0.05f, e), rotationDegrees = 180f * rest)
            TransitionKind.WIPE_LEFT -> wiped(WipeDirection.LEFT, e)
            TransitionKind.WIPE_RIGHT -> wiped(WipeDirection.RIGHT, e)
            TransitionKind.WIPE_UP -> wiped(WipeDirection.UP, e)
            TransitionKind.WIPE_DOWN -> wiped(WipeDirection.DOWN, e)
            TransitionKind.CIRCLE -> LayerLook(circle = if (e >= 1f) null else e)
            TransitionKind.BLUR -> LayerLook(alpha = e, blur = if (e < 0.5f) 1f else 2f * rest)
            TransitionKind.GLITCH -> LayerLook(alpha = if (e >= 0.5f) 1f else 0f, glitch = 1f - abs(2f * e - 1f))
        }
    }

    /** The clip going out, [p] of the way through; untouched at 0. */
    fun outgoing(kind: TransitionKind, p: Float): LayerLook {
        val e = ease(p)
        return when (kind) {
            TransitionKind.DIP_BLACK, TransitionKind.DIP_WHITE -> dipped(kind, minOf(1f, 2f * e))
            TransitionKind.PUSH_LEFT -> LayerLook(offsetX = 0f - e)
            TransitionKind.PUSH_RIGHT -> LayerLook(offsetX = e)
            TransitionKind.PUSH_UP -> LayerLook(offsetY = 0f - e)
            TransitionKind.PUSH_DOWN -> LayerLook(offsetY = e)
            TransitionKind.ZOOM_IN -> LayerLook(scale = 1f + 0.4f * e)
            TransitionKind.ZOOM_OUT -> LayerLook(scale = 1f - 0.4f * e)
            TransitionKind.BLUR -> LayerLook(blur = minOf(1f, 2f * e))
            TransitionKind.GLITCH -> LayerLook(glitch = 1f - abs(2f * e - 1f))
            else -> LayerLook()
        }
    }

    /** Smoothstep: starts and ends gently. */
    private fun ease(p: Float): Float {
        val t = p.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun dipped(kind: TransitionKind, amount: Float): LayerLook {
        val color = if (kind == TransitionKind.DIP_WHITE) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        return if (amount > 0f) LayerLook(dipArgb = color, dip = amount) else LayerLook()
    }

    private fun wiped(direction: WipeDirection, e: Float) = LayerLook(wipe = if (e >= 1f) null else Wipe(direction, e))
}
