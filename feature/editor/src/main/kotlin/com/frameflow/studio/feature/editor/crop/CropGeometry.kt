package com.frameflow.studio.feature.editor.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The crop editor's shapes. [ORIGINAL] is the shown frame's own shape and [FREE] keeps none; the
 * others are fixed shapes, width to height in pixels.
 */
internal enum class CropAspect(val ratio: AspectRatio?) {
    FREE(null),
    ORIGINAL(null),
    R9x16(AspectRatio.Portrait9x16),
    R16x9(AspectRatio.Landscape16x9),
    R1x1(AspectRatio.Square),
    R4x5(AspectRatio.Portrait4x5),
    ;

    /** The width/height in pixels this shape keeps in a frame of [frameAspect], or null for any. */
    fun lockedAspect(frameAspect: Float): Float? = when (this) {
        FREE -> null
        ORIGINAL -> frameAspect
        else -> ratio?.value
    }
}

internal enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** What a drag that starts at a point of the crop editor moves. */
internal sealed interface CropTarget {
    /** The whole crop, from inside it. */
    data object Inside : CropTarget

    /** One corner; the opposite one stays. */
    data class Corner(val handle: CropHandle) : CropTarget
}

/** A graphics layer's rotation and scales that draw the upright picture as the clip shows it. */
internal data class FrameLayer(val rotationZ: Float, val scaleX: Float, val scaleY: Float)

private const val MIN_SIDE = CropRect.MIN_SIDE

/** The crop's width over its height in pixels, in a frame [frameAspect] wide per unit of height. */
internal fun CropRect.pixelAspect(frameAspect: Float): Float = (right - left) / (bottom - top) * frameAspect

/** The crop moved by fractions of the frame, stopping at its edges; its size never changes. */
internal fun CropRect.moved(dx: Float, dy: Float): CropRect {
    val x = dx.coerceIn(-left, 1f - right)
    val y = dy.coerceIn(-top, 1f - bottom)
    return CropRect(left + x, top + y, right + x, bottom + y)
}

/**
 * The crop with the [handle] corner dragged by fractions of the frame; the opposite corner stays.
 * The crop stays in the frame and at least [CropRect.MIN_SIDE] on each side. With [lockedAspect]
 * (width/height in pixels of a frame [frameAspect]) it keeps that shape and grows with the larger
 * of the two movements, so the finger stays on its edge.
 */
internal fun CropRect.resized(
    handle: CropHandle,
    dx: Float,
    dy: Float,
    frameAspect: Float,
    lockedAspect: Float?,
): CropRect {
    val movesLeft = handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT
    val movesTop = handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT
    // The corner that stays, and the room from it to the frame's edges on the dragged side.
    val anchorX = if (movesLeft) right else left
    val anchorY = if (movesTop) bottom else top
    val roomX = if (movesLeft) anchorX else 1f - anchorX
    val roomY = if (movesTop) anchorY else 1f - anchorY
    val cornerX = (if (movesLeft) left else right) + dx
    val cornerY = (if (movesTop) top else bottom) + dy
    val wantedWidth = if (movesLeft) anchorX - cornerX else cornerX - anchorX
    val wantedHeight = if (movesTop) anchorY - cornerY else cornerY - anchorY

    val width: Float
    val height: Float
    if (lockedAspect == null || frameAspect <= 0f) {
        width = wantedWidth.coerceIn(MIN_SIDE, max(MIN_SIDE, roomX))
        height = wantedHeight.coerceIn(MIN_SIDE, max(MIN_SIDE, roomY))
    } else {
        // Width over height in fractions of the frame that gives the locked shape in pixels.
        val shape = lockedAspect / frameAspect
        val smallest = max(MIN_SIDE, MIN_SIDE * shape)
        val largest = max(smallest, min(roomX, roomY * shape))
        width = max(wantedWidth, wantedHeight * shape).coerceIn(smallest, largest)
        height = width / shape
    }
    // Clamped once more: a locked height can round a hair past the frame's edge.
    return CropRect(
        left = (if (movesLeft) anchorX - width else anchorX).coerceIn(0f, 1f),
        top = (if (movesTop) anchorY - height else anchorY).coerceIn(0f, 1f),
        right = (if (movesLeft) anchorX else anchorX + width).coerceIn(0f, 1f),
        bottom = (if (movesTop) anchorY else anchorY + height).coerceIn(0f, 1f),
    )
}

/** The largest crop of [targetAspect] (pixels) in the middle of a frame of [frameAspect]. */
internal fun centeredCrop(frameAspect: Float, targetAspect: Float): CropRect {
    if (frameAspect <= 0f || targetAspect <= 0f) return CropRect.Full
    return if (targetAspect < frameAspect) {
        val width = targetAspect / frameAspect
        CropRect((1f - width) / 2f, 0f, (1f + width) / 2f, 1f)
    } else {
        val height = frameAspect / targetAspect
        CropRect(0f, (1f - height) / 2f, 1f, (1f + height) / 2f)
    }
}

/** The shape the picture shows in: the upright media's, turned by [rotationDegrees]. */
internal fun shownAspect(sourceAspect: Float, rotationDegrees: Int): Float =
    if (isQuarterTurn(rotationDegrees)) 1f / sourceAspect else sourceAspect

/**
 * The transform with [aspect] chosen: a fixed shape replaces the crop with the largest one of that
 * shape in the middle, Original shows the whole frame, and Free keeps the crop as it is.
 * [sourceAspect] is the upright media's shape.
 */
internal fun ClipTransform.withAspect(aspect: CropAspect, sourceAspect: Float): ClipTransform = when (aspect) {
    CropAspect.FREE -> this
    CropAspect.ORIGINAL -> copy(crop = CropRect.Full)
    else -> {
        val frame = shownAspect(sourceAspect, rotationDegrees)
        copy(crop = centeredCrop(frame, aspect.lockedAspect(frame) ?: frame))
    }
}

/**
 * The picture turned 90° clockwise with its crop ([ClipTransform.rotatedClockwise]). When that
 * leaves the crop out of the shape [aspect] holds, the crop is centred again in that shape.
 */
internal fun ClipTransform.rotatedKeeping(aspect: CropAspect, sourceAspect: Float): ClipTransform {
    val turned = rotatedClockwise()
    val frame = shownAspect(sourceAspect, turned.rotationDegrees)
    val locked = aspect.lockedAspect(frame) ?: return turned
    val shape = turned.crop.pixelAspect(frame)
    return if (abs(shape - locked) <= SHAPE_TOLERANCE * locked) turned else turned.copy(crop = centeredCrop(frame, locked))
}

/** Shapes this close count as the same; a crop dragged to a lock is off by rounding only. */
private const val SHAPE_TOLERANCE = 0.01f

/**
 * How to draw the upright picture so it shows rotated, then flipped as shown. A graphics layer
 * scales before it rotates, so after a quarter turn the screen's left-right is the picture's
 * up-down, and the flips trade places.
 */
internal fun frameLayer(transform: ClipTransform): FrameLayer {
    val swap = isQuarterTurn(transform.rotationDegrees)
    val flipX = if (swap) transform.flipVertical else transform.flipHorizontal
    val flipY = if (swap) transform.flipHorizontal else transform.flipVertical
    return FrameLayer(
        rotationZ = transform.rotationDegrees.toFloat(),
        scaleX = if (flipX) -1f else 1f,
        scaleY = if (flipY) -1f else 1f,
    )
}

/** Where in its media [clip] is at [playheadUs], or its nearest end when the playhead is outside it. */
internal fun stillFrameTimeUs(clip: Clip, playheadUs: Long): Long {
    val intoClipUs = (playheadUs - clip.startUs).coerceIn(0, max(0L, clip.durationUs - 1))
    val sourceUs = clip.sourceStartUs + (intoClipUs * clip.speed.toDouble()).toLong()
    return sourceUs.coerceIn(clip.sourceStartUs, max(clip.sourceStartUs, clip.sourceEndUs - 1))
}

/**
 * What a drag from [position] (pixels in a frame of [frameSize]) takes hold of: the nearest corner
 * within [reachPx], else the crop when it starts inside it, else nothing.
 */
internal fun cropTarget(crop: CropRect, position: Offset, frameSize: Size, reachPx: Float): CropTarget? {
    val left = crop.left * frameSize.width
    val top = crop.top * frameSize.height
    val right = crop.right * frameSize.width
    val bottom = crop.bottom * frameSize.height
    val corners = listOf(
        CropHandle.TOP_LEFT to Offset(left, top),
        CropHandle.TOP_RIGHT to Offset(right, top),
        CropHandle.BOTTOM_LEFT to Offset(left, bottom),
        CropHandle.BOTTOM_RIGHT to Offset(right, bottom),
    )
    val (handle, distance) = corners
        .map { (handle, corner) -> handle to hypot(position.x - corner.x, position.y - corner.y) }
        .minBy { it.second }
    return when {
        distance <= reachPx -> CropTarget.Corner(handle)
        position.x in left..right && position.y in top..bottom -> CropTarget.Inside
        else -> null
    }
}

private fun isQuarterTurn(rotationDegrees: Int): Boolean = (rotationDegrees / 90) % 2 != 0
