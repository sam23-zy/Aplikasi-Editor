package com.frameflow.studio.feature.editor.overlay

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.stage.Movable
import com.frameflow.studio.feature.editor.stage.placementGestures
import com.frameflow.studio.feature.editor.stage.placementSteps
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The selected overlay on the stage, beneath the titles. [still] is there while the preview is
 * paused with the playhead in the overlay; with [interactive], its frame shows where the overlay
 * is and the fingers move it: a drag moves it, a pinch sizes it and a twist turns it. [onMoveStart]
 * comes as the fingers pass the touch slop and [onMoved] once, as the last one lifts. Meanwhile,
 * and until the preview draws it again ([OverlayStill.shown]), its picture is drawn here. A tap is
 * left to the stage, which plays and pauses. TalkBack gets the same moves as actions; [label]
 * names the overlay for it.
 */
@Composable
internal fun BoxScope.OverlayStageLayer(
    still: OverlayStill?,
    playing: Boolean,
    onMoveStart: (String) -> Unit,
    onMoved: (String, LayerPlacement) -> Unit,
    label: String = "",
    interactive: Boolean = true,
) {
    val target = still?.takeIf { interactive && !playing }
    // The placement the fingers are giving, and the one given until the still has another.
    var moving by remember { mutableStateOf<Held?>(null) }
    var released by remember { mutableStateOf<Held?>(null) }
    val current by rememberUpdatedState(target)
    val start by rememberUpdatedState(onMoveStart)
    val moved by rememberUpdatedState(onMoved)
    val steps = placementSteps()
    val description = target?.let { stringResource(R.string.editor_overlay_description, label) }
    val colors = FrameflowTheme.colors

    fun placementOf(still: OverlayStill): LayerPlacement {
        moving?.takeIf { it.id == still.clipId }?.let { return it.placement }
        released?.takeIf { it.id == still.clipId && it.from == still }?.let { return it.placement }
        return still.placement
    }

    Box(
        Modifier
            .matchParentSize()
            .testTag("overlay_stage")
            .then(
                // Without an overlay to move, touches go through to the stage beneath.
                if (target != null) {
                    Modifier.placementGestures(
                        target = { current?.let { Movable(it.clipId, it.placement) } },
                        onStart = { id -> start(id) },
                        onMove = { id, placement -> moving = Held(id, placement, from = null) },
                        onEnd = { id, placement ->
                            // Kept until the still the view model gives changes, which is the move arriving.
                            released = Held(id, placement, from = current)
                            moving = null
                            moved(id, placement)
                        },
                    )
                } else {
                    Modifier
                },
            )
            .then(
                if (target != null && description != null) {
                    Modifier.semantics {
                        contentDescription = description
                        customActions = steps.map { (stepLabel, step) ->
                            CustomAccessibilityAction(stepLabel) {
                                val item = current ?: return@CustomAccessibilityAction false
                                moved(item.clipId, step.stepped(item.placement))
                                true
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (still != null) {
            val image = remember(still.shownPicture) { still.shownPicture.asImageBitmap() }
            val placement = placementOf(still)
            val dragged = moving?.id == still.clipId
            val pictureSize = Size(still.picture.width.toFloat(), still.picture.height.toFloat())
            if (still.shown || dragged) {
                Canvas(Modifier.matchParentSize()) {
                    val (topLeft, box) = boxOf(pictureSize, placement)
                    rotate(placement.rotationDegrees, pivot = Offset(placement.centerX * size.width, placement.centerY * size.height)) {
                        drawImage(
                            image = image,
                            dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                            dstSize = IntSize(box.width.roundToInt().coerceAtLeast(1), box.height.roundToInt().coerceAtLeast(1)),
                            alpha = placement.opacity.coerceIn(0f, 1f),
                        )
                    }
                }
            }
            if (target != null || dragged) {
                Canvas(
                    Modifier
                        .matchParentSize()
                        .testTag("overlay_frame"),
                ) {
                    val (topLeft, box) = boxOf(pictureSize, placement)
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

/**
 * Where a picture of [picture]'s size goes on the stage, as the composition puts it: fitted into
 * the frame, sized by the placement's scale about its centre and centred where it says. Its top
 * left and size, before it is turned about that centre.
 */
private fun DrawScope.boxOf(picture: Size, placement: LayerPlacement): Pair<Offset, Size> {
    val fit = min(size.width / picture.width.coerceAtLeast(1f), size.height / picture.height.coerceAtLeast(1f))
    val width = picture.width * fit * placement.scale
    val height = picture.height * fit * placement.scale
    val center = Offset(placement.centerX * size.width, placement.centerY * size.height)
    return Offset(center.x - width / 2, center.y - height / 2) to Size(width, height)
}

/** The fingers' placement for overlay [id]; [from] is the still as it was when they let go. */
private data class Held(val id: String, val placement: LayerPlacement, val from: OverlayStill?)
