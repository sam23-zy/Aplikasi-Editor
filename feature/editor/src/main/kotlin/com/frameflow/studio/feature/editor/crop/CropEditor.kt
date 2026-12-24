package com.frameflow.studio.feature.editor.crop

import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PerspectiveWarp
import com.frameflow.studio.core.media.thumbnail.ThumbnailRequest
import com.frameflow.studio.core.media.thumbnail.VideoFrameRequest
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.feature.editor.ChipRow
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.GroupHeading
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.text.TextSlider
import com.frameflow.studio.feature.editor.wholeLabel
import java.text.NumberFormat
import kotlin.math.min
import kotlin.math.roundToInt

/** Room around the picture, so a corner at its edge can still be taken. */
private val StageMargin = 24.dp

/** How far from a corner a touch takes hold of it. */
private val CornerReach = 24.dp

/** The still frame's short side for videos and long side for photos: sharp on a phone, light in memory. */
private const val VIDEO_FRAME_SHORT_SIDE_PX = 720
private const val PHOTO_LONG_SIDE_PX = 1280

/**
 * Crop, rotate and flip for one clip, on a still frame of it at the playhead with the clip's
 * rotation and flips. Nothing reaches the project until Done, which applies the change as one
 * edit ([onApply], only when something changed) and then closes ([onClose]). The editor covers
 * what is under it and takes its touches.
 *
 * A photo's [perspective] has its own Vertical and Horizontal sliders: the stage follows one as it
 * slides, and its release is an edit of its own ([onPerspective]), as is Reset's straightening.
 */
@Composable
internal fun CropEditor(
    clip: ClipUi,
    playheadUs: Long,
    onApply: (ClipTransform) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    perspective: Perspective? = null,
    onPerspective: (Perspective) -> Unit = {},
) {
    val committed = clip.clip.transform
    // A perspective being slid, shown on the stage until the project's arrives.
    var trying by remember(perspective) { mutableStateOf<Perspective?>(null) }
    // Begins again from the project whenever its value changes, as when an undo replaces it.
    var transform by rememberSaveable(clip.id, committed, stateSaver = TransformSaver) { mutableStateOf(committed) }
    var aspect by rememberSaveable(clip.id, committed) { mutableStateOf(CropAspect.FREE) }
    var loadedAspect by remember(clip.id) { mutableStateOf<Float?>(null) }
    val sourceAspect = uprightAspect(clip) ?: loadedAspect ?: 1f

    Column(
        modifier
            .background(FrameflowTheme.colors.canvas)
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
    ) {
        CropStage(
            clip = clip,
            stillUs = stillFrameTimeUs(clip.clip, playheadUs),
            transform = transform,
            perspective = trying ?: perspective,
            sourceAspect = sourceAspect,
            lockedAspect = aspect.lockedAspect(shownAspect(sourceAspect, transform.rotationDegrees)),
            onCrop = { transform = transform.copy(crop = it) },
            onImageAspect = { loadedAspect = it },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        FfDivider()
        ToolPanel(
            title = stringResource(R.string.editor_tool_crop),
            onDone = {
                if (transform != committed) onApply(transform)
                onClose()
            },
            onReset = {
                transform = ClipTransform()
                aspect = CropAspect.FREE
                if (perspective?.isNone == false) onPerspective(Perspective())
            },
            canReset = transform != ClipTransform() || perspective?.isNone == false,
        ) {
            Column(
                Modifier
                    .heightIn(max = CONTROLS_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
            ) {
                CropControls(
                    aspect = aspect,
                    onAspect = { choice ->
                        aspect = choice
                        transform = transform.withAspect(choice, sourceAspect)
                    },
                    perspective = perspective,
                    onTry = { trying = it },
                    onPerspective = onPerspective,
                    onRotate = { transform = transform.rotatedKeeping(aspect, sourceAspect) },
                    onFlipHorizontally = { transform = transform.flippedHorizontally() },
                    onFlipVertically = { transform = transform.flippedVertically() },
                )
            }
        }
    }
}

/** The frame shapes, a photo's perspective sliders, and Rotate and the flips. */
@Composable
private fun CropControls(
    aspect: CropAspect,
    onAspect: (CropAspect) -> Unit,
    perspective: Perspective?,
    onTry: (Perspective) -> Unit,
    onPerspective: (Perspective) -> Unit,
    onRotate: () -> Unit,
    onFlipHorizontally: () -> Unit,
    onFlipVertically: () -> Unit,
) {
    ChipRow {
        for (choice in CropAspect.entries) {
            FfChip(
                text = choice.label(),
                selected = aspect == choice,
                onClick = { onAspect(choice) },
            )
        }
    }
    if (perspective != null) {
        GroupHeading(stringResource(R.string.photo_crop_perspective))
        PerspectiveSlider(
            label = stringResource(R.string.photo_crop_vertical),
            amount = perspective.vertical,
            onTry = { onTry(perspective.copy(vertical = it)) },
            onCommit = { onPerspective(perspective.copy(vertical = it)) },
        )
        PerspectiveSlider(
            label = stringResource(R.string.photo_crop_horizontal),
            amount = perspective.horizontal,
            onTry = { onTry(perspective.copy(horizontal = it)) },
            onCommit = { onPerspective(perspective.copy(horizontal = it)) },
        )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        ToolButton(
            icon = FfIcons.RotateRight,
            label = stringResource(R.string.editor_rotate),
            onClick = onRotate,
        )
        ToolButton(
            icon = FfIcons.Flip,
            label = stringResource(R.string.editor_flip_horizontal),
            onClick = onFlipHorizontally,
        )
        ToolButton(
            icon = FfIcons.Flip,
            label = stringResource(R.string.editor_flip_vertical),
            onClick = onFlipVertically,
            iconModifier = Modifier.rotate(90f),
        )
    }
}

/** A perspective amount, −1..1, shown as −100..100; tried through [onTry] as it slides, and given to [onCommit] in whole hundredths on release. */
@Composable
private fun PerspectiveSlider(label: String, amount: Float, onTry: (Float) -> Unit, onCommit: (Float) -> Unit) =
    TextSlider(
        key = label,
        label = label,
        committed = amount,
        range = -1f..1f,
        valueText = { wholeLabel((it * HUNDREDTHS).roundToInt()) },
        preview = onTry,
        commit = { onCommit((it * HUNDREDTHS).roundToInt() / HUNDREDTHS) },
    )

private const val HUNDREDTHS = 100f

/** The height the crop's controls scroll within, so the stage keeps its room. */
private val CONTROLS_MAX_HEIGHT = 208.dp

@Composable
private fun CropAspect.label(): String = when (this) {
    CropAspect.FREE -> stringResource(R.string.editor_crop_free)
    CropAspect.ORIGINAL -> stringResource(R.string.editor_ratio_original)
    else -> ratio.toString()
}

/** The upright media's width over height, or null when its size is not known. */
private fun uprightAspect(clip: ClipUi): Float? {
    val width = clip.asset.displayWidth
    val height = clip.asset.displayHeight
    return if (width > 0 && height > 0) width.toFloat() / height else null
}

/** The picture with the crop over it; drag inside the crop to move it, or a corner to resize it. */
@Composable
private fun CropStage(
    clip: ClipUi,
    stillUs: Long,
    transform: ClipTransform,
    perspective: Perspective?,
    sourceAspect: Float,
    lockedAspect: Float?,
    onCrop: (CropRect) -> Unit,
    onImageAspect: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val line = FrameflowTheme.colors.textPrimary
    val frameAspect = shownAspect(sourceAspect, transform.rotationDegrees)
    var dragging by remember { mutableStateOf(false) }
    val crop by rememberUpdatedState(transform.crop)
    val lock by rememberUpdatedState(lockedAspect)
    val currentOnCrop by rememberUpdatedState(onCrop)

    BoxWithConstraints(modifier.background(Color.Black).testTag("crop_stage")) {
        val margin = with(density) { StageMargin.toPx() }
        val stage = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val frame = fitted(frameAspect, Size(stage.width - 2 * margin, stage.height - 2 * margin))
        val origin = Offset((stage.width - frame.width) / 2f, (stage.height - frame.height) / 2f)
        val reach = with(density) { CornerReach.toPx() }

        StillFrame(clip, stillUs, transform, perspective, frame, origin, onImageAspect)
        Canvas(Modifier.fillMaxSize()) { drawCrop(transform.crop, origin, frame, showThirds = dragging, line = line) }
        CropBox(transform.crop, origin, frame)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(frame, origin, reach, frameAspect) {
                    cropGestures(
                        origin = origin,
                        frame = frame,
                        reachPx = reach,
                        frameAspect = frameAspect,
                        crop = { crop },
                        lockedAspect = { lock },
                        onDragging = { dragging = it },
                        onCrop = { currentOnCrop(it) },
                    )
                },
        )
    }
}

/**
 * The clip's frame, drawn upright and then turned and flipped into the frame's place; with a
 * [perspective], warped so the crop shows what the perspective makes of it.
 */
@Composable
private fun StillFrame(
    clip: ClipUi,
    stillUs: Long,
    transform: ClipTransform,
    perspective: Perspective?,
    frame: Size,
    origin: Offset,
    onImageAspect: (Float) -> Unit,
) {
    val warp = remember(perspective, transform.crop, frame) { perspective?.let { warpMatrix(it, transform.crop, frame) } }
    val density = LocalDensity.current
    val request: Any = remember(clip.uri, clip.kind, clip.rotationDegrees, stillUs) {
        if (clip.kind == MediaKind.VIDEO) {
            VideoFrameRequest(clip.uri, stillUs, VIDEO_FRAME_SHORT_SIDE_PX, VIDEO_FRAME_SHORT_SIDE_PX)
        } else {
            ThumbnailRequest(clip.uri, MediaKind.IMAGE, PHOTO_LONG_SIDE_PX, clip.rotationDegrees)
        }
    }
    val layer = frameLayer(transform)
    val sideways = transform.rotationDegrees % 180 != 0
    val uprightWidth = if (sideways) frame.height else frame.width
    val uprightHeight = if (sideways) frame.width else frame.height
    Box(
        modifier = Modifier
            .offset { IntOffset(origin.x.roundToInt(), origin.y.roundToInt()) }
            .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() })
            .then(
                if (warp == null) {
                    Modifier
                } else {
                    Modifier
                        .clipToBounds()
                        .drawWithContent {
                            drawIntoCanvas { canvas ->
                                canvas.save()
                                canvas.nativeCanvas.concat(warp)
                                drawContent()
                                canvas.restore()
                            }
                        }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            onSuccess = { success ->
                val size = success.painter.intrinsicSize
                if (size.width > 0f && size.height > 0f) onImageAspect(size.width / size.height)
            },
            modifier = Modifier
                .requiredSize(with(density) { uprightWidth.toDp() }, with(density) { uprightHeight.toDp() })
                .graphicsLayer {
                    rotationZ = layer.rotationZ
                    scaleX = layer.scaleX
                    scaleY = layer.scaleY
                }
                .background(FrameflowTheme.colors.surface2),
        )
    }
}

/**
 * The warp that takes [perspective]'s part of the cropped picture to the whole of [crop], in
 * pixels of [frame]: within the crop the stage shows just what the photo will. Null when there
 * is nothing to warp.
 */
private fun warpMatrix(perspective: Perspective, crop: CropRect, frame: Size): Matrix? {
    if (perspective.isNone || frame.width <= 0f || frame.height <= 0f) return null
    val quad = PerspectiveWarp.sourceQuad(perspective)
    val left = crop.left * frame.width
    val top = crop.top * frame.height
    val width = (crop.right - crop.left) * frame.width
    val height = (crop.bottom - crop.top) * frame.height
    if (width <= 0f || height <= 0f) return null
    val source = FloatArray(8) { i -> if (i % 2 == 0) left + quad[i] * width else top + quad[i] * height }
    val target = floatArrayOf(left, top, left + width, top, left, top + height, left + width, top + height)
    return Matrix().takeIf { it.setPolyToPoly(source, 0, target, 0, CORNERS) }
}

private const val CORNERS = 4

/** Where the crop is, for TalkBack (how much of the frame it keeps) and for tests. */
@Composable
private fun CropBox(crop: CropRect, origin: Offset, frame: Size) {
    val density = LocalDensity.current
    val description = stringResource(R.string.editor_crop_area)
    val percent = remember { NumberFormat.getPercentInstance() }
    val kept = "${percent.format(crop.right - crop.left)} × ${percent.format(crop.bottom - crop.top)}"
    Box(
        Modifier
            .offset {
                IntOffset(
                    (origin.x + crop.left * frame.width).roundToInt(),
                    (origin.y + crop.top * frame.height).roundToInt(),
                )
            }
            .size(
                with(density) { ((crop.right - crop.left) * frame.width).toDp() },
                with(density) { ((crop.bottom - crop.top) * frame.height).toDp() },
            )
            .testTag("crop_box")
            .semantics {
                contentDescription = description
                stateDescription = kept
            },
    )
}

/** The largest size of [aspect] (width / height) that fits in [space]. */
private fun fitted(aspect: Float, space: Size): Size {
    if (space.width <= 0f || space.height <= 0f || aspect <= 0f) return Size.Zero
    return if (space.width / space.height > aspect) {
        Size(space.height * aspect, space.height)
    } else {
        Size(space.width, space.width / aspect)
    }
}

/**
 * One drag at a time: from inside the crop it moves it, from near a corner it resizes it. The crop
 * follows the finger from where it went down, so a drag pushed against an edge picks up again
 * when it comes back.
 */
private suspend fun PointerInputScope.cropGestures(
    origin: Offset,
    frame: Size,
    reachPx: Float,
    frameAspect: Float,
    crop: () -> CropRect,
    lockedAspect: () -> Float?,
    onDragging: (Boolean) -> Unit,
    onCrop: (CropRect) -> Unit,
) {
    if (frame.width <= 0f || frame.height <= 0f) return
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = crop()
        val target = cropTarget(start, down.position - origin, frame, reachPx) ?: return@awaitEachGesture
        val first = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture

        fun follow(change: PointerInputChange) {
            val moved = change.position - down.position
            val dx = moved.x / frame.width
            val dy = moved.y / frame.height
            onCrop(
                when (target) {
                    CropTarget.Inside -> start.moved(dx, dy)
                    is CropTarget.Corner -> start.resized(target.handle, dx, dy, frameAspect, lockedAspect())
                },
            )
        }

        onDragging(true)
        try {
            follow(first)
            drag(first.id) { change ->
                change.consume()
                follow(change)
            }
        } finally {
            onDragging(false)
        }
    }
}

/** The frame outside the crop dimmed, the crop's border and corners, and thirds while dragging. */
private fun DrawScope.drawCrop(crop: CropRect, origin: Offset, frame: Size, showThirds: Boolean, line: Color) {
    if (frame.width <= 0f || frame.height <= 0f) return
    val left = origin.x + crop.left * frame.width
    val top = origin.y + crop.top * frame.height
    val right = origin.x + crop.right * frame.width
    val bottom = origin.y + crop.bottom * frame.height
    val frameRight = origin.x + frame.width
    val frameBottom = origin.y + frame.height
    val dim = Color.Black.copy(alpha = 0.6f)
    drawRect(dim, Offset(origin.x, origin.y), Size(frame.width, top - origin.y))
    drawRect(dim, Offset(origin.x, bottom), Size(frame.width, frameBottom - bottom))
    drawRect(dim, Offset(origin.x, top), Size(left - origin.x, bottom - top))
    drawRect(dim, Offset(right, top), Size(frameRight - right, bottom - top))

    val width = right - left
    val height = bottom - top
    if (showThirds) {
        val thirds = line.copy(alpha = 0.5f)
        for (i in 1..2) {
            val x = left + width * i / 3f
            val y = top + height * i / 3f
            drawLine(thirds, Offset(x, top), Offset(x, bottom), strokeWidth = 1.dp.toPx())
            drawLine(thirds, Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
        }
    }
    drawRect(line, Offset(left, top), Size(width, height), style = Stroke(width = 1.dp.toPx()))

    val thickness = 3.dp.toPx()
    val arm = min(16.dp.toPx(), min(width, height) / 2f)
    for ((x, y) in listOf(left to top, right to top, left to bottom, right to bottom)) {
        val towardsX = if (x == left) 1f else -1f
        val towardsY = if (y == top) 1f else -1f
        drawLine(line, Offset(x, y), Offset(x + towardsX * arm, y), strokeWidth = thickness)
        drawLine(line, Offset(x, y), Offset(x, y + towardsY * arm), strokeWidth = thickness)
    }
}

/** Keeps an edit in progress across a rotation of the device. */
private val TransformSaver = listSaver<ClipTransform, Any>(
    save = {
        listOf(it.rotationDegrees, it.flipHorizontal, it.flipVertical, it.crop.left, it.crop.top, it.crop.right, it.crop.bottom)
    },
    restore = {
        ClipTransform(
            rotationDegrees = it[0] as Int,
            flipHorizontal = it[1] as Boolean,
            flipVertical = it[2] as Boolean,
            crop = CropRect(it[3] as Float, it[4] as Float, it[5] as Float, it[6] as Float),
        )
    },
)
