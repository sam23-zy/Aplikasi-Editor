package com.frameflow.studio.feature.editor.photo

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.ai.cloud.photo.BrushStroke
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.editor.R
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Erase stage: the whole photo upright, [picture], fitted in the space, with what is brushed
 * over it in the accent colour, half seen, eraser strokes taking it off. A drag paints one stroke
 * at [radius] (a fraction of the photo's long side), handed to [onStroke] on lift as points that
 * are fractions of the photo. Nothing can be brushed until the picture is there, or while
 * [enabled] is false.
 */
@Composable
internal fun BrushCanvas(
    picture: Bitmap?,
    photoWidth: Int,
    photoHeight: Int,
    strokes: List<BrushStroke>,
    radius: Float,
    eraser: Boolean,
    enabled: Boolean,
    onStroke: (List<BrushPoint>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = remember(picture) { picture?.asImageBitmap() }
    val accent = FrameflowTheme.colors.accent
    val placeholder = FrameflowTheme.colors.surface1
    val description = stringResource(R.string.editor_erase_stage)
    var live by remember { mutableStateOf<List<BrushPoint>>(emptyList()) }
    val currentRadius by rememberUpdatedState(radius)
    val currentEraser by rememberUpdatedState(eraser)
    val currentOnStroke by rememberUpdatedState(onStroke)
    BoxWithConstraints(modifier.padding(STAGE_MARGIN), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val boxWidth = constraints.maxWidth
        val boxHeight = constraints.maxHeight
        val frame = fitted(photoWidth, photoHeight, boxWidth, boxHeight)
        if (frame.width <= 0 || frame.height <= 0) return@BoxWithConstraints
        val canBrush = enabled && image != null
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset { frame.offset }
                .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() })
                .background(placeholder)
                .testTag("erase_stage")
                .semantics { contentDescription = description }
                .pointerInput(canBrush, frame) {
                    if (!canBrush) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val long = max(frame.width, frame.height).toFloat()
                        val spacing = MIN_STEP * currentRadius
                        val points = mutableListOf(pointAt(down.position, frame))
                        down.consume()
                        live = points.toList()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val next = pointAt(change.position, frame)
                                val last = points.last()
                                val step = hypot((next.x - last.x) * frame.width / long, (next.y - last.y) * frame.height / long)
                                if (step >= spacing) {
                                    points += next
                                    live = points.toList()
                                }
                                change.consume()
                            }
                            currentOnStroke(points.toList())
                        } finally {
                            live = emptyList()
                        }
                    }
                },
        ) {
            if (image != null) {
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(image = image, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
            }
            // Strokes go on a layer of their own, so the eraser's take off only what was brushed.
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = BRUSH_ALPHA
                    },
            ) {
                strokes.forEach { drawStroke(it.points, it.radius, it.erase, accent) }
                if (live.isNotEmpty()) drawStroke(live, currentRadius, currentEraser, accent)
            }
        }
    }
}

/** The photo's frame fitted in a [boxWidth] × [boxHeight] space, centred. */
private data class Frame(val offset: IntOffset, val width: Int, val height: Int)

private fun fitted(photoWidth: Int, photoHeight: Int, boxWidth: Int, boxHeight: Int): Frame {
    if (photoWidth <= 0 || photoHeight <= 0 || boxWidth <= 0 || boxHeight <= 0) return Frame(IntOffset.Zero, 0, 0)
    val scale = min(boxWidth.toFloat() / photoWidth, boxHeight.toFloat() / photoHeight)
    val width = max(1, (photoWidth * scale).roundToInt())
    val height = max(1, (photoHeight * scale).roundToInt())
    return Frame(IntOffset((boxWidth - width) / 2, (boxHeight - height) / 2), width, height)
}

/** Where [position] (in the frame) falls on the photo, as fractions kept on it. */
private fun pointAt(position: Offset, frame: Frame): BrushPoint =
    BrushPoint((position.x / frame.width).coerceIn(0f, 1f), (position.y / frame.height).coerceIn(0f, 1f))

/** A stroke through [points], [radius] of the long side wide each way, brushing or taking off. */
private fun DrawScope.drawStroke(points: List<BrushPoint>, radius: Float, erase: Boolean, colour: Color) {
    if (points.isEmpty()) return
    val long = max(size.width, size.height)
    val width = 2f * radius * long
    val mode = if (erase) BlendMode.Clear else BlendMode.SrcOver
    if (points.size == 1) {
        drawCircle(colour, radius = width / 2f, center = Offset(points[0].x * size.width, points[0].y * size.height), blendMode = mode)
        return
    }
    val path = Path().apply {
        moveTo(points[0].x * size.width, points[0].y * size.height)
        for (i in 1 until points.size) lineTo(points[i].x * size.width, points[i].y * size.height)
    }
    drawPath(path, colour, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = mode)
}

/** How much of the photo shows through what is brushed. */
private const val BRUSH_ALPHA = 0.45f

/** Points closer than this share of the radius to the last one kept are dropped. */
private const val MIN_STEP = 0.25f

private val STAGE_MARGIN = 12.dp
