package com.frameflow.studio.feature.editor.stage

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputEventHandler
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.feature.editor.R
import kotlin.math.PI
import kotlin.math.abs

/** What the fingers move: item [id], which sits at [placement]. */
internal data class Movable(val id: String, val placement: LayerPlacement)

/**
 * Drag, pinch and twist on [target], wherever on the stage the fingers are: its placement follows
 * them in shares of the stage. [onStart] fires as the fingers pass the touch slop, [onMove] with
 * each placement they give, and [onEnd] once, as the last one lifts. Until the slop is passed it
 * may still be a tap, which is left unconsumed for the stage. A new composition's callbacks are
 * used from then on, without the gesture starting again. Compose gives touches to the topmost of
 * overlapping layers that takes them, so a layer adds this only while it has something to move.
 */
internal fun Modifier.placementGestures(
    target: () -> Movable?,
    onStart: (String) -> Unit,
    onMove: (String, LayerPlacement) -> Unit,
    onEnd: (String, LayerPlacement) -> Unit,
): Modifier = this then PlacementGesturesElement(target, onStart, onMove, onEnd)

private data class PlacementGesturesElement(
    val target: () -> Movable?,
    val onStart: (String) -> Unit,
    val onMove: (String, LayerPlacement) -> Unit,
    val onEnd: (String, LayerPlacement) -> Unit,
) : ModifierNodeElement<PlacementGesturesNode>() {
    override fun create() = PlacementGesturesNode(target, onStart, onMove, onEnd)

    override fun update(node: PlacementGesturesNode) {
        node.target = target
        node.onStart = onStart
        node.onMove = onMove
        node.onEnd = onEnd
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "placementGestures"
    }
}

/** Reads its callbacks as the gesture goes, so newer ones take over without interrupting it. */
private class PlacementGesturesNode(
    var target: () -> Movable?,
    var onStart: (String) -> Unit,
    var onMove: (String, LayerPlacement) -> Unit,
    var onEnd: (String, LayerPlacement) -> Unit,
) : DelegatingNode() {
    init {
        delegate(SuspendingPointerInputModifierNode(PointerInputEventHandler { follow() }))
    }

    private suspend fun PointerInputScope.follow() = awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val item = target() ?: return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        var placement = item.placement
        var pastSlop = false
        var pan = Offset.Zero
        var zoom = 1f
        var rotation = 0f
        var event: PointerEvent
        do {
            event = awaitPointerEvent()
            if (!pastSlop && event.changes.any { it.isConsumed }) break
            val panChange = event.calculatePan()
            val zoomChange = event.calculateZoom()
            val rotationChange = event.calculateRotation()
            // Until the fingers have gone far enough it may still be a tap, for the stage; then the
            // item catches up with them all at once.
            val step = if (pastSlop) {
                Turn(panChange, zoomChange, rotationChange)
            } else {
                pan += panChange
                zoom *= zoomChange
                rotation += rotationChange
                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                pastSlop = pan.getDistance() > slop ||
                    abs(1 - zoom) * centroidSize > slop ||
                    abs(rotation * PI.toFloat() * centroidSize / HALF_TURN) > slop
                if (pastSlop) {
                    onStart(item.id)
                    Turn(pan, zoom, rotation)
                } else {
                    null
                }
            }
            if (step != null) {
                placement = step.applyTo(placement, size)
                onMove(item.id, placement)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (pastSlop) onEnd(item.id, placement)
    }
}

/** A pan in pixels of the stage, a zoom and a clockwise turn in degrees. */
internal data class Turn(val pan: Offset, val zoom: Float, val rotation: Float) {
    fun applyTo(placement: LayerPlacement, stage: IntSize): LayerPlacement = placement.copy(
        centerX = placement.centerX + pan.x / stage.width.coerceAtLeast(1),
        centerY = placement.centerY + pan.y / stage.height.coerceAtLeast(1),
        scale = placement.scale * zoom,
        rotationDegrees = placement.rotationDegrees + rotation,
    ).clamped()

    /** [placement] moved by this step as TalkBack gives it: the step is in shares of the frame. */
    fun stepped(placement: LayerPlacement): LayerPlacement = applyTo(placement, IntSize(STEP_FRAME, STEP_FRAME))
}

/** The moves TalkBack offers on the stage's selected item, each with its label. */
@Composable
internal fun placementSteps(): List<Pair<String, Turn>> = listOf(
    stringResource(R.string.editor_layer_move_left) to Turn(Offset(-MOVE_STEP * STEP_FRAME, 0f), 1f, 0f),
    stringResource(R.string.editor_layer_move_right) to Turn(Offset(MOVE_STEP * STEP_FRAME, 0f), 1f, 0f),
    stringResource(R.string.editor_layer_move_up) to Turn(Offset(0f, -MOVE_STEP * STEP_FRAME), 1f, 0f),
    stringResource(R.string.editor_layer_move_down) to Turn(Offset(0f, MOVE_STEP * STEP_FRAME), 1f, 0f),
    stringResource(R.string.editor_layer_bigger) to Turn(Offset.Zero, SIZE_STEP, 0f),
    stringResource(R.string.editor_layer_smaller) to Turn(Offset.Zero, 1f / SIZE_STEP, 0f),
    stringResource(R.string.editor_layer_turn_left) to Turn(Offset.Zero, 1f, -TURN_STEP),
    stringResource(R.string.editor_layer_turn_right) to Turn(Offset.Zero, 1f, TURN_STEP),
)

private const val HALF_TURN = 180f

/** TalkBack moves are worked out on a stage of this many pixels a side: shares of the frame. */
private const val STEP_FRAME = 1000
private const val MOVE_STEP = 0.05f
private const val SIZE_STEP = 1.1f
private const val TURN_STEP = 15f
