package com.frameflow.studio.core.model

import kotlin.math.roundToInt

/**
 * Where the point [u], [v] of the upright picture shows once this transform has turned, flipped
 * and cropped it, as fractions of the shown picture with y down (outside 0..1 when cropped away).
 * The same maths as the photo renderer's, for a picture stored upright.
 */
fun ClipTransform.shownPoint(u: Float, v: Float): FloatArray {
    var (dx, dy) = when (quarterTurns()) {
        1 -> 1f - v to u
        2 -> 1f - u to 1f - v
        3 -> v to 1f - u
        else -> u to v
    }
    if (flipHorizontal) dx = 1f - dx
    if (flipVertical) dy = 1f - dy
    return floatArrayOf((dx - crop.left) / (crop.right - crop.left), (dy - crop.top) / (crop.bottom - crop.top))
}

/** The shown picture's width over its height, for an upright picture [uprightWidth] × [uprightHeight] pixels. */
fun ClipTransform.shownAspect(uprightWidth: Int, uprightHeight: Int): Float {
    val sideways = quarterTurns() % 2 == 1
    val width = (if (sideways) uprightHeight else uprightWidth) * (crop.right - crop.left)
    val height = (if (sideways) uprightWidth else uprightHeight) * (crop.bottom - crop.top)
    return width / height
}

private fun ClipTransform.quarterTurns(): Int = Math.floorMod((rotationDegrees / 90f).roundToInt(), 4)
