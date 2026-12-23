package com.frameflow.studio.feature.editor.text

import android.graphics.Bitmap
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.feature.editor.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A title drawn for the stage, at the preview's frame size, with Android's usual colours. [bitmap]
 * was drawn at [renderScale], which is the title's own scale unless that would have been too large.
 * [shown]: the stage draws it, as the preview leaves it out or has not drawn it again yet;
 * otherwise it is there only to frame the selected title.
 */
@Immutable
data class StillText(
    val text: TextClip,
    val bitmap: Bitmap,
    val renderScale: Float,
    /** The width in pixels of the frame it was drawn for. */
    val frameWidth: Int,
    val shown: Boolean,
)

/**
 * Titles over the preview. The stills [StillText.shown] are drawn where the playhead is in them;
 * with [interactive], the selected title there, while the preview is paused, has a frame and
 * follows the fingers: a drag moves it, a pinch sizes it and a twist turns it. [onMoveStart] comes
 * as the fingers pass the touch slop and [onMoved] once, as the last one lifts. A tap is left to the
 * stage, which plays and pauses. TalkBack gets the same moves as actions.
 */
@Composable
internal fun BoxScope.TextStageOverlay(
    stills: List<StillText>,
    selectedId: String?,
    playheadUs: Long,
    playing: Boolean,
    onMoveStart: (String) -> Unit,
    onMoved: (String, LayerPlacement) -> Unit,
    interactive: Boolean = true,
) {
    val visible = stills.filter { playheadUs >= it.text.startUs && playheadUs < it.text.endUs }
    val target = visible.firstOrNull { it.text.id == selectedId }?.takeIf { interactive && !playing }
    // The placement the fingers are giving, and the one given until the title has it.
    var moving by remember { mutableStateOf<Moving?>(null) }
    var released by remember { mutableStateOf<Moving?>(null) }
    val current by rememberUpdatedState(target)
    val start by rememberUpdatedState(onMoveStart)
    val moved by rememberUpdatedState(onMoved)
    val images = remember { ImageCache() }
    val steps = textSteps()
    val description = target?.let { stringResource(R.string.editor_text_description, it.text.text) }
    val colors = FrameflowTheme.colors

    fun placementOf(still: StillText): LayerPlacement {
        moving?.takeIf { it.id == still.text.id }?.let { return it.placement }
        released?.takeIf { it.id == still.text.id && it.from == still.text }?.let { return it.placement }
        return still.text.placement
    }

    Box(
        Modifier
            .matchParentSize()
            .testTag("text_stage")
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val still = current ?: return@awaitEachGesture
                    val slop = viewConfiguration.touchSlop
                    var placement = still.text.placement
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
                        // Until the fingers have gone far enough it may still be a tap, for the
                        // stage; then the title catches up with them all at once.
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
                                start(still.text.id)
                                Turn(pan, zoom, rotation)
                            } else {
                                null
                            }
                        }
                        if (step != null) {
                            placement = step.applyTo(placement, size)
                            moving = Moving(still.text.id, placement, still.text)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    val result = moving
                    if (pastSlop && result != null) {
                        released = result
                        moving = null
                        moved(result.id, result.placement)
                    }
                }
            }
            .then(
                if (target != null && description != null) {
                    Modifier.semantics {
                        contentDescription = description
                        customActions = steps.map { (label, step) ->
                            CustomAccessibilityAction(label) {
                                val still = current ?: return@CustomAccessibilityAction false
                                moved(still.text.id, step.applyTo(still.text.placement, IntSize(STEP_FRAME, STEP_FRAME)))
                                true
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Canvas(Modifier.matchParentSize()) {
            for (still in visible) {
                val placement = placementOf(still)
                val dragged = moving?.id == still.text.id
                if (still.shown || dragged) drawStill(images.of(still.bitmap), still, placement)
                if (still === target || dragged) {
                    val (topLeft, box) = boxOf(still, placement)
                    rotate(placement.rotationDegrees, pivot = Offset(placement.centerX * size.width, placement.centerY * size.height)) {
                        // A dark edge under the light one keeps the frame clear on any picture.
                        drawRect(colors.scrim, topLeft, box, style = Stroke(width = 3.dp.toPx()))
                        drawRect(colors.accent, topLeft, box, style = Stroke(width = 1.5.dp.toPx()))
                    }
                }
            }
        }
    }
}

/** Where a still's bitmap goes on the stage: its top left and size, before it is turned. */
private fun DrawScope.boxOf(still: StillText, placement: LayerPlacement): Pair<Offset, Size> {
    val stage = size.width / still.frameWidth.coerceAtLeast(1)
    val factor = placement.scale / still.renderScale * stage
    val width = still.bitmap.width * factor
    val height = still.bitmap.height * factor
    val center = Offset(placement.centerX * size.width, placement.centerY * size.height)
    return Offset(center.x - width / 2, center.y - height / 2) to Size(width, height)
}

private fun DrawScope.drawStill(image: ImageBitmap, still: StillText, placement: LayerPlacement) {
    val (topLeft, box) = boxOf(still, placement)
    rotate(placement.rotationDegrees, pivot = Offset(topLeft.x + box.width / 2, topLeft.y + box.height / 2)) {
        drawImage(
            image = image,
            dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
            dstSize = IntSize(box.width.roundToInt().coerceAtLeast(1), box.height.roundToInt().coerceAtLeast(1)),
            alpha = placement.opacity.coerceIn(0f, 1f),
        )
    }
}

/** The fingers' placement for title [id]; [from] is the title as the fingers found it. */
private data class Moving(val id: String, val placement: LayerPlacement, val from: TextClip)

/** A pan in pixels of the stage, a zoom and a clockwise turn in degrees. */
private data class Turn(val pan: Offset, val zoom: Float, val rotation: Float) {
    fun applyTo(placement: LayerPlacement, stage: IntSize): LayerPlacement = placement.copy(
        centerX = placement.centerX + pan.x / stage.width.coerceAtLeast(1),
        centerY = placement.centerY + pan.y / stage.height.coerceAtLeast(1),
        scale = placement.scale * zoom,
        rotationDegrees = placement.rotationDegrees + rotation,
    ).clamped()
}

/** Each bitmap's image for drawing, kept while it is the one drawn. */
private class ImageCache {
    private var images = HashMap<Bitmap, ImageBitmap>()

    fun of(bitmap: Bitmap): ImageBitmap = images.getOrPut(bitmap) {
        // Older bitmaps are let go: the stage draws a few at a time.
        if (images.size > MAX_IMAGES) images = HashMap()
        bitmap.asImageBitmap()
    }
}

@Composable
private fun textSteps(): List<Pair<String, Turn>> = listOf(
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
private const val MAX_IMAGES = 8
