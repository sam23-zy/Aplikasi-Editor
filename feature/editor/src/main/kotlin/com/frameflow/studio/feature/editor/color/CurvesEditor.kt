package com.frameflow.studio.feature.editor.color

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.color.CurveTable
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CurveChannel
import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.HslBand
import com.frameflow.studio.core.model.ToneCurves
import com.frameflow.studio.feature.editor.R

/** Room around the curve's box, so the end points can be reached. */
private val EDGE = 14.dp
private val TOUCH_RADIUS = 24.dp
private val POINT_RADIUS = 5.dp

/**
 * A tone curve to shape by hand. A tap adds a point; a point follows a drag; an inner point
 * dragged well above or below the box, or double-tapped, goes. [onPreview] follows a drag and
 * [onCommit] ends every change.
 */
@Composable
internal fun CurvesEditor(
    points: List<CurvePoint>,
    color: Color,
    description: String,
    onPreview: (List<CurvePoint>) -> Unit,
    onCommit: (List<CurvePoint>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val current by rememberUpdatedState(points)
    val preview by rememberUpdatedState(onPreview)
    val commit by rememberUpdatedState(onCommit)
    val lastTap = remember { LastTap() }
    Box(
        modifier
            .clip(FrameflowTheme.shapes.small)
            .background(colors.surface2)
            .testTag("curves_editor")
            .semantics { contentDescription = description }
            .pointerInput(Unit) { editCurve({ current }, { preview(it) }, { commit(it) }, lastTap) },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val edge = EDGE.toPx()
            val box = CurveBox(edge, edge, size.width - 2 * edge, size.height - 2 * edge)
            drawGrid(box, colors.hairline)
            drawCurve(box, points, color)
            for (point in points) {
                val at = box.toPixels(point)
                drawCircle(colors.canvas, radius = POINT_RADIUS.toPx() + 1.5.dp.toPx(), center = at)
                drawCircle(color, radius = POINT_RADIUS.toPx(), center = at)
            }
        }
    }
}

/** The curve's 0..1 square on the editor, y up. */
private class CurveBox(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun toPixels(point: CurvePoint) = Offset(left + point.x * width, top + (1f - point.y) * height)

    /** x clamped to 0..1, y as far as the finger is (it may leave the box). */
    fun toCurve(at: Offset): Pair<Float, Float> = ((at.x - left) / width).coerceIn(0f, 1f) to 1f - (at.y - top) / height
}

/** The point last tapped, for double taps. */
private class LastTap {
    var index = -1
    var timeMillis = 0L
}

private suspend fun PointerInputScope.editCurve(
    points: () -> List<CurvePoint>,
    onPreview: (List<CurvePoint>) -> Unit,
    onCommit: (List<CurvePoint>) -> Unit,
    lastTap: LastTap,
) {
    awaitEachGesture {
        val edge = EDGE.toPx()
        val box = CurveBox(edge, edge, size.width - 2 * edge, size.height - 2 * edge)
        if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
        val down = awaitFirstDown()
        val start = points()
        val radius = TOUCH_RADIUS.toPx()
        val hit = start.indices
            .map { it to (box.toPixels(start[it]) - down.position).getDistance() }
            .filter { it.second <= radius }
            .minByOrNull { it.second }
            ?.first
        val moved = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
        if (moved == null) {
            // Lifted without moving: a tap, unless the gesture was taken away.
            val lifted = currentEvent.changes.any { it.id == down.id && it.changedToUp() }
            if (!lifted) return@awaitEachGesture
            if (hit == null) {
                val (x, y) = box.toCurve(down.position)
                CurveGeometry.add(start, x, y)?.let(onCommit)
                lastTap.index = -1
            } else {
                val double = lastTap.index == hit && down.uptimeMillis - lastTap.timeMillis <= viewConfiguration.doubleTapTimeoutMillis
                if (double) {
                    val removed = CurveGeometry.remove(start, hit)
                    if (removed != start) onCommit(removed)
                    lastTap.index = -1
                } else {
                    lastTap.index = hit
                    lastTap.timeMillis = down.uptimeMillis
                }
            }
            return@awaitEachGesture
        }
        lastTap.index = -1
        if (hit == null) return@awaitEachGesture
        var result = start
        fun follow(at: Offset) {
            val (x, y) = box.toCurve(at)
            val inner = hit in 1 until start.lastIndex
            result = if (inner && CurveGeometry.shouldRemove(y)) CurveGeometry.remove(start, hit) else CurveGeometry.move(start, hit, x, y)
            onPreview(result)
        }
        follow(moved.position)
        val lifted = drag(moved.id) { change ->
            follow(change.position)
            change.consume()
        }
        when {
            // Taken away mid-drag (by the system, say): the curve goes back as it was.
            !lifted -> onPreview(start)
            result != start -> onCommit(result)
        }
    }
}

private fun DrawScope.drawGrid(box: CurveBox, color: Color) {
    val stroke = 1.dp.toPx()
    for (i in 0..4) {
        val x = box.left + box.width * i / 4f
        val y = box.top + box.height * i / 4f
        drawLine(color, Offset(x, box.top), Offset(x, box.top + box.height), stroke)
        drawLine(color, Offset(box.left, y), Offset(box.left + box.width, y), stroke)
    }
    drawLine(color, Offset(box.left, box.top + box.height), Offset(box.left + box.width, box.top), stroke)
}

private fun DrawScope.drawCurve(box: CurveBox, points: List<CurvePoint>, color: Color) {
    val table = CurveTable.curve(points)
    val path = Path()
    for (i in table.indices) {
        val at = box.toPixels(CurvePoint(i / (table.size - 1f), table[i]))
        if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
    }
    drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
}

/** Channel chips, the chosen channel's curve, and how to shape it. */
@Composable
internal fun CurvesControls(grade: ColorGrade, onPreview: (ColorGrade) -> Unit, onCommit: (ColorGrade) -> Unit) {
    var channel by rememberSaveable { mutableStateOf(CurveChannel.MASTER) }
    val points = grade.curves.points(channel)
    fun with(curve: List<CurvePoint>) = grade.copy(curves = grade.curves.with(channel, curve))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
            for (each in CurveChannel.entries) {
                FfChip(text = stringResource(each.label), selected = each == channel, onClick = { channel = each })
            }
        }
        FfButton(
            text = stringResource(R.string.editor_reset),
            onClick = { onCommit(with(ToneCurves.Straight)) },
            style = FfButtonStyle.Ghost,
            enabled = points != ToneCurves.Straight,
            compact = true,
        )
    }
    CurvesEditor(
        points = points,
        color = channel.color,
        description = stringResource(R.string.editor_curves_description),
        onPreview = { onPreview(with(it)) },
        onCommit = { onCommit(with(it)) },
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
    )
    Text(
        text = stringResource(R.string.editor_curves_hint),
        style = FrameflowTheme.typography.caption,
        color = FrameflowTheme.colors.textTertiary,
    )
}

@get:StringRes
private val CurveChannel.label: Int
    get() = when (this) {
        CurveChannel.MASTER -> R.string.editor_curves_rgb
        CurveChannel.RED -> R.string.editor_hsl_red
        CurveChannel.GREEN -> R.string.editor_hsl_green
        CurveChannel.BLUE -> R.string.editor_hsl_blue
    }

private val CurveChannel.color: Color
    @Composable get() = when (this) {
        CurveChannel.MASTER -> FrameflowTheme.colors.textPrimary
        CurveChannel.RED -> HslBand.RED.swatch
        CurveChannel.GREEN -> HslBand.GREEN.swatch
        CurveChannel.BLUE -> HslBand.BLUE.swatch
    }
