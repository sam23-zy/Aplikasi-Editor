package com.frameflow.studio.feature.editor.text

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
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
import com.frameflow.studio.core.model.placementAt
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.stage.Movable
import com.frameflow.studio.feature.editor.stage.placementGestures
import com.frameflow.studio.feature.editor.stage.placementSteps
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
 * Titles over the preview. The stills [StillText.shown] are drawn where the playhead is in them,
 * placed as their keyframes (or placement) put them there; with [interactive], the selected title
 * there, while the preview is paused, has a frame and follows the fingers from there: a drag moves
 * it, a pinch sizes it and a twist turns it. [onMoveStart] comes as the fingers pass the touch slop
 * and [onMoved] once, as the last one lifts. A tap is left to the stage, which plays and pauses.
 * TalkBack gets the same moves as actions.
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
    // The title as the fingers found it.
    var grabbed by remember { mutableStateOf<TextClip?>(null) }
    val current by rememberUpdatedState(target)
    val playhead by rememberUpdatedState(playheadUs)
    val start by rememberUpdatedState(onMoveStart)
    val moved by rememberUpdatedState(onMoved)
    val images = remember { ImageCache() }
    val steps = placementSteps()
    val description = target?.let { stringResource(R.string.editor_text_description, it.text.text) }
    val colors = FrameflowTheme.colors

    fun placementOf(still: StillText): LayerPlacement {
        moving?.takeIf { it.id == still.text.id }?.let { return it.placement }
        released?.takeIf { it.id == still.text.id && it.from == still.text }?.let { return it.placement }
        return still.text.placementAt(playheadUs)
    }

    Box(
        Modifier
            .matchParentSize()
            .testTag("text_stage")
            .then(
                // Without a title to move, touches go through to the overlay's layer beneath.
                if (target != null) {
                    Modifier.placementGestures(
                        target = { current?.let { Movable(it.text.id, it.text.placementAt(playhead)) } },
                        onStart = { id ->
                            grabbed = current?.text
                            start(id)
                        },
                        onMove = { id, placement -> grabbed?.let { moving = Moving(id, placement, it) } },
                        onEnd = { id, placement ->
                            released = moving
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
                        customActions = steps.map { (label, step) ->
                            CustomAccessibilityAction(label) {
                                val still = current ?: return@CustomAccessibilityAction false
                                moved(still.text.id, step.stepped(still.text.placementAt(playhead)))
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

/** Each bitmap's image for drawing, kept while it is the one drawn. */
private class ImageCache {
    private var images = HashMap<Bitmap, ImageBitmap>()

    fun of(bitmap: Bitmap): ImageBitmap = images.getOrPut(bitmap) {
        // Older bitmaps are let go: the stage draws a few at a time.
        if (images.size > MAX_IMAGES) images = HashMap()
        bitmap.asImageBitmap()
    }
}

private const val MAX_IMAGES = 8
