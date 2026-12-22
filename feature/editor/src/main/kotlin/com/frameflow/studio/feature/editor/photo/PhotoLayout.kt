package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.min

/**
 * Where a frame of [aspect] (width over height) sits at zoom 1 on a [width]×[height] canvas: as
 * large as fits inside [inset] from each side, centred. Empty when nothing fits.
 */
internal fun fittedFrame(aspect: Float, width: Float, height: Float, inset: Float): Rect {
    val roomWidth = width - 2 * inset
    val roomHeight = height - 2 * inset
    if (roomWidth <= 0f || roomHeight <= 0f || aspect <= 0f) return Rect.Zero
    val frameWidth = min(roomWidth, roomHeight * aspect)
    val frameHeight = frameWidth / aspect
    val left = (width - frameWidth) / 2
    val top = (height - frameHeight) / 2
    return Rect(left, top, left + frameWidth, top + frameHeight)
}

/**
 * How far the photo is zoomed: [scale] times its fitted size, with the frame point
 * ([centerX], [centerY]), in fractions of the frame, at the fitted frame's centre. The photo
 * always covers its fitted frame, so it never slides out of place.
 */
@Immutable
internal data class PhotoZoom(val scale: Float = 1f, val centerX: Float = 0.5f, val centerY: Float = 0.5f) {
    /** The whole frame's place on the canvas, given its place at zoom 1. */
    fun displayed(fitted: Rect): Rect {
        val width = fitted.width * scale
        val height = fitted.height * scale
        val left = fitted.center.x - centerX * width
        val top = fitted.center.y - centerY * height
        return Rect(left, top, left + width, top + height)
    }

    /** Zoomed by [factor] about [focus], a canvas point that keeps the frame point under it. */
    fun zoomedBy(factor: Float, focus: Offset, fitted: Rect): PhotoZoom {
        if (fitted.isEmpty) return this
        val shown = displayed(fitted)
        val pointX = (focus.x - shown.left) / shown.width
        val pointY = (focus.y - shown.top) / shown.height
        val newScale = (scale * factor).coerceIn(1f, MAX_SCALE)
        val newWidth = fitted.width * newScale
        val newHeight = fitted.height * newScale
        val left = focus.x - pointX * newWidth
        val top = focus.y - pointY * newHeight
        return PhotoZoom(newScale, (fitted.center.x - left) / newWidth, (fitted.center.y - top) / newHeight).clamped()
    }

    /** Moved with a finger that travelled [pan] canvas pixels. */
    fun pannedBy(pan: Offset, fitted: Rect): PhotoZoom {
        if (fitted.isEmpty) return this
        return copy(centerX = centerX - pan.x / (fitted.width * scale), centerY = centerY - pan.y / (fitted.height * scale)).clamped()
    }

    /** A double tap: back to fitted when zoomed, else zoomed in on [focus]. */
    fun toggled(focus: Offset, fitted: Rect): PhotoZoom =
        if (scale > 1f) PhotoZoom() else zoomedBy(DOUBLE_TAP_SCALE / scale, focus, fitted)

    /** Keeps the photo over its whole fitted frame. */
    private fun clamped(): PhotoZoom {
        val margin = 1f / (2f * scale)
        return copy(centerX = centerX.coerceIn(margin, 1f - margin), centerY = centerY.coerceIn(margin, 1f - margin))
    }

    companion object {
        const val MAX_SCALE = 5f
        const val DOUBLE_TAP_SCALE = 2.5f
    }
}

/**
 * The part of the frame a [width]×[height] canvas shows when the frame lies at [displayed], in
 * fractions of the frame; it reaches past 0 and 1 where the canvas shows more than the frame.
 */
internal fun viewOf(displayed: Rect, width: Float, height: Float): Rect = Rect(
    left = -displayed.left / displayed.width,
    top = -displayed.top / displayed.height,
    right = (width - displayed.left) / displayed.width,
    bottom = (height - displayed.top) / displayed.height,
)
