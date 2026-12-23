package com.frameflow.studio.feature.editor.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.stage.StageStill
import com.frameflow.studio.feature.editor.stage.StillLayer

/**
 * The selected overlay on the stage, beneath the titles. [still] is there while the preview is
 * paused with the playhead in the overlay; with [interactive], its frame shows where the overlay
 * is and the fingers move it: a drag moves it, a pinch sizes it and a twist turns it. [onMoveStart]
 * comes as the fingers pass the touch slop and [onMoved] once, as the last one lifts. Meanwhile,
 * and until the preview draws it again ([StageStill.shown]), its picture is drawn here. A tap is
 * left to the stage, which plays and pauses. TalkBack gets the same moves as actions; [label]
 * names the overlay for it.
 *
 * A tool can have the fingers instead, the overlay staying where it is:
 * - [picking], the Chroma key panel's eyedropper: a tap on the overlay gives [onPick] the picture
 *   point under it, and a tap off it does nothing;
 * - [masking], the Mask panel: [mask]'s outline is drawn on the overlay and a one-finger drag
 *   moves its centre, held to the picture, given to [onMaskMoved] on release. A tap is left to the
 *   stage.
 */
@Composable
internal fun BoxScope.OverlayStageLayer(
    still: StageStill?,
    playing: Boolean,
    onMoveStart: (String) -> Unit,
    onMoved: (String, LayerPlacement) -> Unit,
    label: String = "",
    interactive: Boolean = true,
    picking: Boolean = false,
    onPick: (u: Float, v: Float) -> Unit = { _, _ -> },
    mask: LayerMask? = null,
    masking: Boolean = false,
    onMaskMoved: (String, LayerMask) -> Unit = { _, _ -> },
) {
    StillLayer(
        still = still,
        playing = playing,
        onMoveStart = onMoveStart,
        onMoved = onMoved,
        description = stringResource(R.string.editor_overlay_description, label),
        tag = "overlay",
        framed = true,
        interactive = interactive,
        movable = !picking && !masking,
    )
    val target = still?.takeIf { interactive && !playing } ?: return
    when {
        picking -> PickLayer(target, onPick)
        masking && mask != null -> MaskLayer(target, mask, onMaskMoved)
    }
}

/** Taps on the stage for the eyedropper: on [still]'s picture they give its point to [onPick]; off it nothing happens. */
@Composable
private fun BoxScope.PickLayer(still: StageStill, onPick: (Float, Float) -> Unit) {
    val current by rememberUpdatedState(still)
    val pick by rememberUpdatedState(onPick)
    val hint = stringResource(R.string.editor_chroma_pick_hint)
    Box(
        Modifier
            .matchParentSize()
            .testTag("overlay_pick")
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    val item = current
                    OverlayGeometry.pictureAt(at.x, at.y, size.width.toFloat(), size.height.toFloat(), item.placement, item.aspect)
                        ?.let { pick(it.x, it.y) }
                }
            }
            .semantics { contentDescription = hint },
    )
}

/**
 * [mask]'s outline on [still]'s picture, and a one-finger drag anywhere on the stage that moves its
 * centre as far as the finger goes, held to the picture. [onMoved] gets the mask once, as the
 * finger lifts; until a tap passes the touch slop it is left to the stage. TalkBack moves the
 * centre in steps.
 */
@Composable
private fun BoxScope.MaskLayer(still: StageStill, mask: LayerMask, onMoved: (String, LayerMask) -> Unit) {
    // The mask the finger is giving, and the one given until the panel's mask changes (its move arriving).
    var dragged by remember { mutableStateOf<LayerMask?>(null) }
    var released by remember { mutableStateOf<Pair<LayerMask, LayerMask>?>(null) }
    val current by rememberUpdatedState(still)
    val currentMask by rememberUpdatedState(mask)
    val moved by rememberUpdatedState(onMoved)
    val colors = FrameflowTheme.colors
    val description = stringResource(R.string.editor_tool_mask)
    val steps = maskSteps()
    val shown = dragged ?: released?.takeIf { (from, _) -> from == mask }?.second ?: mask
    Box(
        Modifier
            .matchParentSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val item = current
                    val from = currentMask
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    val grabbed = OverlayGeometry.pictureOf(down.position.x, down.position.y, width, height, item.placement, item.aspect)
                    var pastSlop = false
                    var centred = from
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!pastSlop && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) pastSlop = true
                        if (pastSlop) {
                            val at = OverlayGeometry.pictureOf(change.position.x, change.position.y, width, height, item.placement, item.aspect)
                            centred = from.copy(
                                centerX = (from.centerX + at.x - grabbed.x).coerceIn(0f, 1f),
                                centerY = (from.centerY + at.y - grabbed.y).coerceIn(0f, 1f),
                            )
                            dragged = centred
                            if (change.positionChanged()) change.consume()
                        }
                        if (!change.pressed) break
                    }
                    if (pastSlop) {
                        released = from to centred
                        dragged = null
                        moved(item.clipId, centred)
                    }
                }
            }
            .semantics {
                contentDescription = description
                customActions = steps.map { (label, step) ->
                    CustomAccessibilityAction(label) {
                        val from = currentMask
                        moved(
                            current.clipId,
                            from.copy(centerX = (from.centerX + step.x).coerceIn(0f, 1f), centerY = (from.centerY + step.y).coerceIn(0f, 1f)),
                        )
                        true
                    }
                }
            },
    ) {
        Canvas(
            Modifier
                .matchParentSize()
                .testTag("overlay_mask"),
        ) {
            drawMask(shown, still, line = colors.textPrimary, under = colors.scrim)
        }
    }
}

/** [mask]'s edges on [still]'s picture, clipped to it, and a dot at its centre: a [line] over a darker [under] one, clear on any picture. */
private fun DrawScope.drawMask(mask: LayerMask, still: StageStill, line: Color, under: Color) {
    fun stage(point: Offset): Offset = OverlayGeometry.stageAt(point.x, point.y, size.width, size.height, still.placement, still.aspect)
    val picture = Path().apply {
        val corners = listOf(Offset(0f, 0f), Offset(1f, 0f), Offset(1f, 1f), Offset(0f, 1f)).map(::stage)
        moveTo(corners[0].x, corners[0].y)
        corners.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    val outline = Path().apply {
        OverlayGeometry.maskOutline(mask, still.aspect).forEach { points ->
            points.map(::stage).forEachIndexed { i, point -> if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
        }
    }
    clipPath(picture) {
        drawPath(outline, under, style = Stroke(width = 3.dp.toPx()))
        drawPath(outline, line, style = Stroke(width = 1.5.dp.toPx()))
    }
    val centre = stage(Offset(mask.centerX, mask.centerY))
    drawCircle(under, radius = HANDLE_RADIUS.toPx() + 1.5.dp.toPx(), center = centre)
    drawCircle(line, radius = HANDLE_RADIUS.toPx(), center = centre)
}

/** The moves TalkBack offers on a mask's centre, each with its label, in shares of the picture. */
@Composable
private fun maskSteps(): List<Pair<String, Offset>> = listOf(
    stringResource(R.string.editor_layer_move_left) to Offset(-MASK_STEP, 0f),
    stringResource(R.string.editor_layer_move_right) to Offset(MASK_STEP, 0f),
    stringResource(R.string.editor_layer_move_up) to Offset(0f, -MASK_STEP),
    stringResource(R.string.editor_layer_move_down) to Offset(0f, MASK_STEP),
)

private val HANDLE_RADIUS = 4.dp
private const val MASK_STEP = 0.05f
