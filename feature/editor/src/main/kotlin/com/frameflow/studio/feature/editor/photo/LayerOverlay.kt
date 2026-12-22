package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoGeometry
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.feature.editor.LayerUi
import com.frameflow.studio.feature.editor.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Layers mode over the photo canvas. A tap picks the layer under it, or none. With a layer
 * picked, a drag moves it, a pinch sizes it and a twist turns it: [onMove] follows the fingers
 * and [onMoved] comes once, as the last one lifts. With none picked the gestures are left to the
 * canvas, which zooms. The picked layer has a frame, and TalkBack gets the same moves as actions.
 *
 * [frame] is where the whole photo is shown; [layers] are as shown, bottom first.
 */
@Composable
internal fun BoxScope.LayerOverlay(
    frame: Rect,
    layers: List<ImageLayer>,
    aspects: Map<String, Float>,
    selectedId: String?,
    selectedName: String?,
    onSelect: (String?) -> Unit,
    onMove: (ImageLayer) -> Unit,
    onMoved: (ImageLayer) -> Unit,
) {
    val selected = layers.firstOrNull { it.id == selectedId }
    val touch = LayerTouch(frame, layers, aspects, selected)
    val current by rememberUpdatedState(touch)
    val select by rememberUpdatedState(onSelect)
    val move by rememberUpdatedState(onMove)
    val moved by rememberUpdatedState(onMoved)
    val steps = accessibilitySteps()
    val description = selectedName?.let { stringResource(R.string.editor_layer_description, it) }
    val colors = FrameflowTheme.colors

    Box(
        Modifier
            .matchParentSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = current.selected
                    val slop = viewConfiguration.touchSlop
                    var moving: ImageLayer? = null
                    var pastSlop = false
                    var tap = true
                    var pan = Offset.Zero
                    var zoom = 1f
                    var rotation = 0f
                    var event: PointerEvent
                    do {
                        event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) {
                            tap = false
                            break
                        }
                        if (event.changes.size > 1) tap = false
                        val panChange = event.calculatePan()
                        val zoomChange = event.calculateZoom()
                        val rotationChange = event.calculateRotation()
                        // Until the fingers have gone far enough it may still be a tap; then the
                        // layer catches up with them all at once and follows from there.
                        val step = if (pastSlop) {
                            Change(panChange, zoomChange, rotationChange)
                        } else {
                            pan += panChange
                            zoom *= zoomChange
                            rotation += rotationChange
                            val centroidSize = event.calculateCentroidSize(useCurrent = false)
                            pastSlop = pan.getDistance() > slop ||
                                abs(1 - zoom) * centroidSize > slop ||
                                abs(rotation * PI.toFloat() * centroidSize / HALF_TURN) > slop
                            if (pastSlop) tap = false
                            if (pastSlop) Change(pan, zoom, rotation) else null
                        }
                        if (step != null && start != null) {
                            val next = LayerGestures.transform(moving ?: start, current.frameSize, step.pan, step.zoom, step.rotation)
                            moving = next
                            move(next)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    val result = moving
                    if (result != null) {
                        moved(result)
                    } else if (tap) {
                        // Taken here, so the canvas does not count it towards a double tap.
                        event.changes.forEach { it.consume() }
                        select(current.hit(down.position))
                    }
                }
            }
            .then(
                if (selected != null && description != null) {
                    Modifier.semantics {
                        contentDescription = description
                        customActions = steps.map { (label, step) ->
                            CustomAccessibilityAction(label) {
                                val layer = current.selected ?: return@CustomAccessibilityAction false
                                moved(step.applyTo(layer, current.frameSize))
                                true
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (selected != null) {
            Canvas(
                Modifier
                    .matchParentSize()
                    .testTag("layer_frame"),
            ) {
                val corners = PhotoGeometry.layerCorners(selected, touch.frameSize, aspects[selected.id] ?: 1f)
                fun corner(i: Int) = Offset(
                    frame.left + (corners[2 * i] + 1f) / 2f * frame.width,
                    frame.top + (1f - corners[2 * i + 1]) / 2f * frame.height,
                )
                val outline = Path().apply {
                    // Top-left, top-right, bottom-right, bottom-left.
                    for ((n, i) in listOf(0, 1, 3, 2).withIndex()) {
                        val point = corner(i)
                        if (n == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                    }
                    close()
                }
                // A dark edge under the accent keeps the frame clear on light and dark pictures.
                drawPath(outline, colors.scrim, style = Stroke(width = 3.dp.toPx()))
                drawPath(outline, colors.accent, style = Stroke(width = 1.5.dp.toPx()))
                for (i in 0 until 4) drawCircle(colors.accent, radius = 4.dp.toPx(), center = corner(i))
            }
        }
    }
}

/** Each layer's width over height as shown upright, by layer id; square when its size is not known. */
internal fun aspectsOf(layers: List<LayerUi>): Map<String, Float> = layers.associate { ui ->
    val width = ui.asset.displayWidth
    val height = ui.asset.displayHeight
    ui.id to if (width > 0 && height > 0) width.toFloat() / height else 1f
}

private class LayerTouch(val frame: Rect, val layers: List<ImageLayer>, val aspects: Map<String, Float>, val selected: ImageLayer?) {
    val frameSize = PixelSize(frame.width.roundToInt().coerceAtLeast(1), frame.height.roundToInt().coerceAtLeast(1))

    fun hit(position: Offset): String? {
        if (frame.width <= 0f || frame.height <= 0f) return null
        val x = (position.x - frame.left) / frame.width
        val y = (position.y - frame.top) / frame.height
        return LayerGestures.hit(layers, frameSize, aspects, x, y)
    }
}

/** A pan in pixels of the shown frame, a zoom and a clockwise turn in degrees. */
private data class Change(val pan: Offset, val zoom: Float, val rotation: Float)

/** One TalkBack step: a move by a share of the frame, a size factor or a turn. */
private data class Step(val dx: Float = 0f, val dy: Float = 0f, val zoom: Float = 1f, val turn: Float = 0f) {
    fun applyTo(layer: ImageLayer, frame: PixelSize): ImageLayer =
        LayerGestures.transform(layer, frame, Offset(dx * frame.width, dy * frame.height), zoom, turn)
}

@Composable
private fun accessibilitySteps(): List<Pair<String, Step>> = listOf(
    stringResource(R.string.editor_layer_move_left) to Step(dx = -MOVE_STEP),
    stringResource(R.string.editor_layer_move_right) to Step(dx = MOVE_STEP),
    stringResource(R.string.editor_layer_move_up) to Step(dy = -MOVE_STEP),
    stringResource(R.string.editor_layer_move_down) to Step(dy = MOVE_STEP),
    stringResource(R.string.editor_layer_bigger) to Step(zoom = SIZE_STEP),
    stringResource(R.string.editor_layer_smaller) to Step(zoom = 1f / SIZE_STEP),
    stringResource(R.string.editor_layer_turn_left) to Step(turn = -TURN_STEP),
    stringResource(R.string.editor_layer_turn_right) to Step(turn = TURN_STEP),
)

private const val HALF_TURN = 180f
private const val MOVE_STEP = 0.05f
private const val SIZE_STEP = 1.1f
private const val TURN_STEP = 15f
