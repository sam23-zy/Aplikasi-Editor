package com.frameflow.studio.feature.editor.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MaskShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Where a placed picture is on the stage, as the composition and the stage's still put it: fitted
 * into the frame at scale 1, keeping its aspect, sized about its centre by the placement's scale,
 * centred where the placement says and turned clockwise about that centre. Picture points are
 * fractions of the picture, v down; stage points are pixels of the frame.
 */
object OverlayGeometry {
    /**
     * The picture point (fractions, v down) of an overlay placed at [placement] under stage point
     * (x, y), in pixels of a [frameWidth]×[frameHeight] frame; null outside the picture. At scale 1
     * the picture fits the frame, keeping [pictureAspect].
     */
    fun pictureAt(x: Float, y: Float, frameWidth: Float, frameHeight: Float, placement: LayerPlacement, pictureAspect: Float): Offset? =
        pictureOf(x, y, frameWidth, frameHeight, placement, pictureAspect).takeIf { it.x in 0f..1f && it.y in 0f..1f }

    /** As [pictureAt], past the picture's edges too: a point off it has fractions outside 0..1. */
    fun pictureOf(x: Float, y: Float, frameWidth: Float, frameHeight: Float, placement: LayerPlacement, pictureAspect: Float): Offset {
        val box = boxSize(frameWidth, frameHeight, placement.scale, pictureAspect)
        val dx = x - placement.centerX * frameWidth
        val dy = y - placement.centerY * frameHeight
        val (cos, sin) = turnOf(placement.rotationDegrees)
        // Turned back into the picture's own axes.
        val along = dx * cos + dy * sin
        val down = -dx * sin + dy * cos
        return Offset(along / box.width + HALF, down / box.height + HALF)
    }

    /** The stage point of picture point (u, v); the inverse of [pictureAt]. */
    fun stageAt(u: Float, v: Float, frameWidth: Float, frameHeight: Float, placement: LayerPlacement, pictureAspect: Float): Offset {
        val box = boxSize(frameWidth, frameHeight, placement.scale, pictureAspect)
        val along = (u - HALF) * box.width
        val down = (v - HALF) * box.height
        val (cos, sin) = turnOf(placement.rotationDegrees)
        return Offset(
            placement.centerX * frameWidth + along * cos - down * sin,
            placement.centerY * frameHeight + along * sin + down * cos,
        )
    }

    /** The picture's size on the stage before it is turned: fitted into the frame, then [scale]d. */
    internal fun boxSize(frameWidth: Float, frameHeight: Float, scale: Float, pictureAspect: Float): Size {
        val aspect = pictureAspect.takeIf { it.isFinite() && it > 0f } ?: 1f
        val width = (min(frameWidth, frameHeight * aspect) * scale).coerceAtLeast(MIN_SIDE_PX)
        return Size(width, (width / aspect).coerceAtLeast(MIN_SIDE_PX))
    }

    /**
     * The edges of [mask] on a picture of [pictureAspect], where it is half clear, as lines of
     * picture points (fractions, v down), each a list of points to join. A closed shape ends where it
     * starts; a line, and a mirror's two edges, reach past the picture for the stage to clip.
     */
    fun maskOutline(mask: LayerMask, pictureAspect: Float): List<List<Offset>> {
        val aspect = pictureAspect.takeIf { it.isFinite() && it > 0f } ?: 1f
        // In mask space: picture heights, before the mask's turn (as KeyMaths measures it).
        val halfX = mask.width * aspect / 2f
        val halfY = mask.height / 2f
        // From any centre on the picture, past its farthest corner.
        val reach = 2f * (aspect + 1f)
        val lines = when (mask.shape) {
            MaskShape.LINEAR -> listOf(listOf(Offset(-reach, 0f), Offset(reach, 0f)))
            MaskShape.MIRROR -> listOf(
                listOf(Offset(-reach, -halfY), Offset(reach, -halfY)),
                listOf(Offset(-reach, halfY), Offset(reach, halfY)),
            )
            MaskShape.CIRCLE -> listOf(
                List(CIRCLE_STEPS + 1) { i ->
                    val angle = FULL_TURN * (i % CIRCLE_STEPS) / CIRCLE_STEPS
                    Offset(halfX * cos(angle), halfY * sin(angle))
                },
            )
            MaskShape.RECTANGLE -> listOf(roundedBox(halfX, halfY, radius = mask.roundness * min(halfX, halfY)))
        }
        val (cos, sin) = turnOf(mask.rotationDegrees)
        return lines.map { line ->
            line.map { point ->
                Offset(
                    mask.centerX + (point.x * cos - point.y * sin) / aspect,
                    mask.centerY + point.x * sin + point.y * cos,
                )
            }
        }
    }

    /** A box of half size ([halfX], [halfY]) with corners rounded to [radius], round from its right edge, ending where it starts. */
    private fun roundedBox(halfX: Float, halfY: Float, radius: Float): List<Offset> {
        val corners = listOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f)
        val points = corners.flatMapIndexed { quarter, (signX, signY) ->
            val centre = Offset(signX * (halfX - radius), signY * (halfY - radius))
            List(CORNER_STEPS + 1) { step ->
                val angle = (quarter + step.toFloat() / CORNER_STEPS) * QUARTER_TURN
                centre + Offset(radius * cos(angle), radius * sin(angle))
            }
        }
        return points + points.first()
    }

    /** Cosine and sine of a clockwise turn of [degrees] on the stage (v down). */
    private fun turnOf(degrees: Float): Pair<Float, Float> {
        val radians = Math.toRadians(degrees.toDouble())
        return cos(radians).toFloat() to sin(radians).toFloat()
    }

    private const val HALF = 0.5f
    private const val MIN_SIDE_PX = 1f
    private const val FULL_TURN = (2 * PI).toFloat()
    private const val QUARTER_TURN = (PI / 2).toFloat()
    private const val CIRCLE_STEPS = 72
    private const val CORNER_STEPS = 8
}
