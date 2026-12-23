package com.frameflow.studio.feature.editor.transitions

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FfColors
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TransitionKind
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A transition halfway through, as a small picture: the clip going out fills the frame in a dark
 * tone, the one coming in is lighter, and arrows show which way things move. Null draws None: the
 * two clips side by side, a plain cut. It is decoration; the tile's name says what it is.
 */
@Composable
internal fun TransitionGlyph(kind: TransitionKind?, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val tones = remember(colors) { GlyphTones.of(colors) }
    Canvas(modifier) { drawGlyph(kind, tones) }
}

/** The theme's colours a glyph is drawn in. */
private class GlyphTones(
    val out: Color,
    val into: Color,
    val mark: Color,
    val seam: Color,
    val black: Color,
    val white: Color,
) {
    companion object {
        fun of(colors: FfColors) = GlyphTones(
            out = colors.surface3,
            into = colors.textTertiary,
            mark = colors.textPrimary,
            seam = colors.canvas,
            black = if (colors.isDark) colors.canvas else colors.textPrimary,
            white = if (colors.isDark) colors.textPrimary else colors.canvas,
        )
    }
}

/** Which way a clip moves across the frame. */
private enum class Way(val dx: Float, val dy: Float) {
    LEFT(-1f, 0f),
    RIGHT(1f, 0f),
    UP(0f, -1f),
    DOWN(0f, 1f),
}

private fun DrawScope.drawGlyph(kind: TransitionKind?, t: GlyphTones) {
    when (kind) {
        null -> cut(t)
        TransitionKind.DISSOLVE -> {
            drawRect(t.out)
            drawRect(Brush.horizontalGradient(listOf(t.into.copy(alpha = 0f), t.into)))
        }
        TransitionKind.DIP_BLACK -> drawRect(Brush.horizontalGradient(listOf(t.out, t.black, t.into)))
        TransitionKind.DIP_WHITE -> drawRect(Brush.horizontalGradient(listOf(t.out, t.white, t.into)))
        TransitionKind.SLIDE_LEFT -> slide(Way.LEFT, t)
        TransitionKind.SLIDE_RIGHT -> slide(Way.RIGHT, t)
        TransitionKind.SLIDE_UP -> slide(Way.UP, t)
        TransitionKind.SLIDE_DOWN -> slide(Way.DOWN, t)
        TransitionKind.PUSH_LEFT -> push(Way.LEFT, t)
        TransitionKind.PUSH_RIGHT -> push(Way.RIGHT, t)
        TransitionKind.PUSH_UP -> push(Way.UP, t)
        TransitionKind.PUSH_DOWN -> push(Way.DOWN, t)
        TransitionKind.ZOOM_IN -> zoom(growing = true, t)
        TransitionKind.ZOOM_OUT -> zoom(growing = false, t)
        TransitionKind.SPIN -> spin(t)
        TransitionKind.WIPE_LEFT -> wipe(Way.LEFT, t)
        TransitionKind.WIPE_RIGHT -> wipe(Way.RIGHT, t)
        TransitionKind.WIPE_UP -> wipe(Way.UP, t)
        TransitionKind.WIPE_DOWN -> wipe(Way.DOWN, t)
        TransitionKind.CIRCLE -> {
            drawRect(t.out)
            drawCircle(t.into, radius = size.height * 0.36f)
        }
        TransitionKind.BLUR -> {
            drawRect(t.out)
            drawRect(Brush.radialGradient(listOf(t.into, t.into.copy(alpha = 0f)), center, radius = size.height * 0.6f))
        }
        TransitionKind.GLITCH -> glitch(t)
    }
}

/** The two clips side by side with a seam between them. */
private fun DrawScope.cut(t: GlyphTones) {
    val half = size.width / 2
    drawRect(t.out, size = Size(half, size.height))
    drawRect(t.into, topLeft = Offset(half, 0f), size = Size(size.width - half, size.height))
    drawLine(t.seam, Offset(half, 0f), Offset(half, size.height), strokeWidth = SEAM.toPx())
}

/** The clip coming in moves over the one going out, which stays where it is. */
private fun DrawScope.slide(way: Way, t: GlyphTones) {
    drawRect(t.out)
    val part = incomingPart(way)
    drawRect(t.into, part.topLeft, part.size)
    arrow(part.center, way.dx, way.dy, t.mark)
}

/** Both clips move: the one going out is pushed off by the one coming in. */
private fun DrawScope.push(way: Way, t: GlyphTones) {
    val part = incomingPart(way)
    val rest = Rect(Offset.Zero, size).let { whole ->
        when (way) {
            Way.LEFT -> whole.copy(right = part.left)
            Way.RIGHT -> whole.copy(left = part.right)
            Way.UP -> whole.copy(bottom = part.top)
            Way.DOWN -> whole.copy(top = part.bottom)
        }
    }
    drawRect(t.out, rest.topLeft, rest.size)
    drawRect(t.into, part.topLeft, part.size)
    val seam = SEAM.toPx()
    when (way) {
        Way.LEFT -> drawLine(t.seam, Offset(part.left, 0f), Offset(part.left, size.height), seam)
        Way.RIGHT -> drawLine(t.seam, Offset(part.right, 0f), Offset(part.right, size.height), seam)
        Way.UP -> drawLine(t.seam, Offset(0f, part.top), Offset(size.width, part.top), seam)
        Way.DOWN -> drawLine(t.seam, Offset(0f, part.bottom), Offset(size.width, part.bottom), seam)
    }
    arrow(rest.center, way.dx, way.dy, t.mark)
    arrow(part.center, way.dx, way.dy, t.mark)
}

/** A soft edge sweeps across, showing the clip coming in behind it. */
private fun DrawScope.wipe(way: Way, t: GlyphTones) {
    drawRect(t.out)
    val clear = t.into.copy(alpha = 0f)
    val edge = arrayOf(0f to clear, 0.38f to clear, 0.62f to t.into, 1f to t.into)
    val brush = when (way) {
        Way.LEFT -> Brush.horizontalGradient(*edge)
        Way.RIGHT -> Brush.horizontalGradient(*edge.reversedStops())
        Way.UP -> Brush.verticalGradient(*edge)
        Way.DOWN -> Brush.verticalGradient(*edge.reversedStops())
    }
    drawRect(brush)
    arrow(incomingPart(way).center, way.dx, way.dy, t.mark)
}

/** In: the clip coming in grows out of the middle. Out: it shrinks into the frame from beyond it. */
private fun DrawScope.zoom(growing: Boolean, t: GlyphTones) {
    drawRect(t.out)
    val share = if (growing) 0.42f else 0.78f
    val halfWidth = size.width * share / 2
    val halfHeight = size.height * share / 2
    val inner = Rect(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight)
    drawRect(t.into, inner.topLeft, inner.size)
    val reach = 4.dp.toPx()
    for (corner in listOf(inner.topLeft, inner.topRight, inner.bottomLeft, inner.bottomRight)) {
        val away = corner - center
        val length = sqrt(away.x * away.x + away.y * away.y)
        val dx = away.x / length
        val dy = away.y / length
        if (growing) {
            arrow(corner + Offset(dx, dy) * reach, dx, dy, t.mark, half = 3.dp.toPx())
        } else {
            arrow(corner - Offset(dx, dy) * reach, -dx, -dy, t.mark, half = 3.dp.toPx())
        }
    }
}

/** The clip coming in turns in, with an arrow round it. */
private fun DrawScope.spin(t: GlyphTones) {
    drawRect(t.out)
    val side = size.height * 0.52f
    rotate(30f, center) {
        drawRect(t.into, topLeft = center - Offset(side / 2, side / 2), size = Size(side, side))
    }
    val radius = size.height * 0.42f
    val stroke = MARK.toPx()
    val startDegrees = -200f
    val sweepDegrees = 220f
    drawArc(
        color = t.mark,
        startAngle = startDegrees,
        sweepAngle = sweepDegrees,
        useCenter = false,
        topLeft = center - Offset(radius, radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    // The head at the arc's end, turning clockwise.
    val end = Math.toRadians((startDegrees + sweepDegrees).toDouble())
    val tip = center + Offset(cos(end).toFloat(), sin(end).toFloat()) * radius
    chevron(tip, -sin(end).toFloat(), cos(end).toFloat(), t.mark)
}

/** The clip coming in breaks through in shifted bands. */
private fun DrawScope.glitch(t: GlyphTones) {
    drawRect(t.out)
    val w = size.width
    val h = size.height
    drawRect(t.into, Offset(w * 0.14f, h * 0.16f), Size(w * 0.6f, h * 0.2f))
    drawRect(t.into, Offset(w * 0.32f, h * 0.42f), Size(w * 0.62f, h * 0.16f))
    drawRect(t.into, Offset(w * 0.06f, h * 0.64f), Size(w * 0.52f, h * 0.18f))
}

/** The part of the frame a clip moving [way] has come into, from the side it entered at. */
private fun DrawScope.incomingPart(way: Way): Rect {
    val w = size.width
    val h = size.height
    return when (way) {
        Way.LEFT -> Rect(w * (1 - SHARE), 0f, w, h)
        Way.RIGHT -> Rect(0f, 0f, w * SHARE, h)
        Way.UP -> Rect(0f, h * (1 - SHARE), w, h)
        Way.DOWN -> Rect(0f, 0f, w, h * SHARE)
    }
}

/** A short arrow through [centre], pointing along the unit vector ([dx], [dy]). */
private fun DrawScope.arrow(centre: Offset, dx: Float, dy: Float, color: Color, half: Float = 5.dp.toPx()) {
    val along = Offset(dx, dy)
    val tip = centre + along * half
    drawLine(color, centre - along * half, tip, MARK.toPx(), StrokeCap.Round)
    chevron(tip, dx, dy, color)
}

/** An arrowhead at [tip], pointing along the unit vector ([dx], [dy]). */
private fun DrawScope.chevron(tip: Offset, dx: Float, dy: Float, color: Color) {
    val head = 3.dp.toPx()
    val back = Offset(dx, dy) * head
    val side = Offset(-dy, dx) * head
    drawLine(color, tip, tip - back + side, MARK.toPx(), StrokeCap.Round)
    drawLine(color, tip, tip - back - side, MARK.toPx(), StrokeCap.Round)
}

private fun Array<Pair<Float, Color>>.reversedStops(): Array<Pair<Float, Color>> =
    map { (stop, color) -> 1f - stop to color }.reversed().toTypedArray()

/** How much of the frame the clip coming in has taken in the moving kinds. */
private const val SHARE = 0.55f

private val SEAM = 2.dp
private val MARK = 1.5.dp
