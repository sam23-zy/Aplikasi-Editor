package com.frameflow.studio.feature.editor.timeline

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.thumbnail.VideoFrameRequest
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.trimmedBy
import com.frameflow.studio.core.ui.MediaThumbnail
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.speedLabel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private val RulerHeight = 22.dp
private val TrackGap = 6.dp
private val TrackHeight = 56.dp
private val BottomSpace = 10.dp

/** Height of the whole timeline: ruler, track and the space under it. */
internal val TimelineHeight = RulerHeight + TrackGap + TrackHeight + BottomSpace

private val TileWidth = 44.dp
private val HandleWidth = 16.dp

/** How far past a handle a touch still takes it. */
private val HandleReach = 12.dp

/** A dragged edge closer than this to the playhead lands on it. */
private val SnapDistance = 8.dp

/** Clips this far outside the screen are composed too, so frames are ready when they scroll in. */
private val OffscreenMargin = 64.dp
private val RulerLabelSpacing = 72.dp
private val MinFlingVelocity = 150.dp
private val AddTarget = 48.dp
private val AddButtonSize = 36.dp

/**
 * The project's main track under a playhead fixed in the middle. Dragging scrubs (and a fling
 * carries on), pinching zooms, a tap selects or deselects a clip, the selected clip's handles trim
 * it with the result shown live and reported on release (snapping to the playhead), and a long
 * press lifts a clip so it can be dropped elsewhere. Only what is on screen is composed, so a
 * two-hour project costs no more than a short one.
 *
 * [dpPerSecond] is the saved zoom; 0 fits the whole project in the width.
 */
@Composable
internal fun TimelineView(
    clips: List<ClipUi>,
    selectedClipId: String?,
    playheadUs: Long,
    durationUs: Long,
    dpPerSecond: Float,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onZoom: (Float) -> Unit,
    onSelect: (String?) -> Unit,
    onTrim: (String, TrimEdge, Long) -> Unit,
    onMove: (String, Int) -> Unit,
    onAddMedia: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interaction = remember { TimelineInteraction() }
    // A pinch shows its zoom at once; the saved zoom takes over once it arrives.
    LaunchedEffect(dpPerSecond) { interaction.pinchPxPerSecond = null }
    val actions by rememberUpdatedState(TimelineActions(onScrub, onScrubEnd, onZoom, onSelect, onTrim, onMove))
    val playheadLabel = stringResource(R.string.editor_playhead)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(TimelineHeight)
            .clipToBounds()
            .testTag("timeline"),
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val metrics = remember(density, widthPx) { density.timelineMetrics(widthPx) }
        val frame = TimelineFrame(
            clips = clips,
            selectedClipId = selectedClipId,
            playheadUs = interaction.scrubUs ?: playheadUs,
            durationUs = durationUs.coerceAtLeast(0),
            scale = timelineScale(interaction.pinchPxPerSecond, dpPerSecond, density.density, durationUs, widthPx),
            metrics = metrics,
        )
        val currentFrame by rememberUpdatedState(frame)
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    timelineGestures(interaction, { currentFrame }, { actions }, haptics, scope)
                }
                // TalkBack cannot drag the timeline, so the playhead is also an adjustable value.
                .semantics {
                    contentDescription = playheadLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = frame.playheadUs.toFloat(),
                        range = 0f..frame.durationUs.coerceAtLeast(1).toFloat(),
                    )
                    setProgress { target ->
                        actions.onScrub(target.toLong().coerceIn(0, currentFrame.durationUs))
                        actions.onScrubEnd()
                        true
                    }
                },
        ) {
            Ruler(frame, Modifier.fillMaxWidth().height(RulerHeight))
            ClipLayer(frame, interaction, onSelect = { actions.onSelect(it) }, Modifier.matchParentSize())
        }
        Playhead(Modifier.matchParentSize())
        AddButton(
            onClick = onAddMedia,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = RulerHeight + TrackGap + (TrackHeight - AddTarget) / 2, end = 4.dp),
        )
    }
}

/** Gesture state that lives only while a finger is down or a fling runs. */
@Stable
private class TimelineInteraction {
    /** The zoom while pinching, until the saved zoom catches up. */
    var pinchPxPerSecond by mutableStateOf<Float?>(null)

    /** The playhead while scrubbing or flinging. */
    var scrubUs by mutableStateOf<Long?>(null)
    var trim by mutableStateOf<TrimDrag?>(null)
    var lift by mutableStateOf<Lift?>(null)
    var fling: Job? = null
}

private data class TrimDrag(val clipId: String, val edge: TrimEdge, val deltaUs: Long)

private data class Lift(val clipId: String, val offsetPx: Float)

private class TimelineActions(
    val onScrub: (Long) -> Unit,
    val onScrubEnd: () -> Unit,
    val onZoom: (Float) -> Unit,
    val onSelect: (String?) -> Unit,
    val onTrim: (String, TrimEdge, Long) -> Unit,
    val onMove: (String, Int) -> Unit,
)

private class TimelineMetrics(
    val widthPx: Float,
    val trackTopPx: Float,
    val trackHeightPx: Float,
    val tileWidthPx: Float,
    val handleWidthPx: Float,
    val handleReachPx: Float,
    val marginPx: Float,
    val snapPx: Float,
    val minFlingPx: Float,
) {
    val centrePx: Float get() = widthPx / 2f
}

private fun Density.timelineMetrics(widthPx: Float) = TimelineMetrics(
    widthPx = widthPx,
    trackTopPx = (RulerHeight + TrackGap).toPx(),
    trackHeightPx = TrackHeight.toPx(),
    tileWidthPx = TileWidth.toPx(),
    handleWidthPx = HandleWidth.toPx(),
    handleReachPx = HandleReach.toPx(),
    marginPx = OffscreenMargin.toPx(),
    snapPx = SnapDistance.toPx(),
    minFlingPx = MinFlingVelocity.toPx(),
)

private fun timelineScale(pinchPx: Float?, dpPerSecond: Float, density: Float, durationUs: Long, widthPx: Float): TimelineScale =
    when {
        pinchPx != null -> TimelineScale(pinchPx)
        dpPerSecond > 0f -> TimelineScale(
            (dpPerSecond * density).coerceIn(TimelineScale.MIN_PX_PER_SECOND, TimelineScale.MAX_PX_PER_SECOND),
        )
        else -> TimelineScale.fitting(durationUs, widthPx)
    }

private sealed interface Hit {
    data object Empty : Hit

    class OnClip(val clip: ClipUi) : Hit

    class OnHandle(val clip: ClipUi, val edge: TrimEdge) : Hit
}

/** The timeline as it is drawn now: where every time is on screen, and what a touch lands on. */
private class TimelineFrame(
    val clips: List<ClipUi>,
    val selectedClipId: String?,
    val playheadUs: Long,
    val durationUs: Long,
    val scale: TimelineScale,
    val metrics: TimelineMetrics,
) {
    /** Screen x of timeline time [us]; worked out from the playhead so long projects keep their precision. */
    fun xOf(us: Long): Float = metrics.centrePx + scale.toPx(us - playheadUs)

    fun timeAt(x: Float): Long = playheadUs + scale.toUs(x - metrics.centrePx)

    fun hitTest(position: Offset): Hit {
        val top = metrics.trackTopPx
        if (position.y < top || position.y > top + metrics.trackHeightPx) return Hit.Empty
        val selected = clips.firstOrNull { it.id == selectedClipId }?.takeUnless { it.offline }
        if (selected != null) {
            // The handles sit just outside the clip's edges; on a tiny clip the nearer one wins.
            val left = xOf(selected.startUs)
            val right = xOf(selected.startUs + selected.durationUs)
            val width = metrics.handleWidthPx
            val reach = metrics.handleReachPx
            val onStart = position.x >= left - width - reach && position.x <= left + reach
            val onEnd = position.x >= right - reach && position.x <= right + width + reach
            if (onStart || onEnd) {
                val startIsNearer = abs(position.x - (left - width / 2)) <= abs(position.x - (right + width / 2))
                val edge = if (onStart && (!onEnd || startIsNearer)) TrimEdge.START else TrimEdge.END
                return Hit.OnHandle(selected, edge)
            }
        }
        val timeUs = timeAt(position.x)
        val clip = clips.firstOrNull { timeUs >= it.startUs && timeUs < it.startUs + it.durationUs } ?: return Hit.Empty
        return Hit.OnClip(clip)
    }

    /** Where the clip at [index] lands when dropped [offsetPx] from where it is. */
    fun dropIndexFor(index: Int, offsetPx: Float): Int {
        val clip = clips[index]
        return dropIndex(clips.map { it.clip }, index, clip.startUs + clip.durationUs / 2 + scale.toUs(offsetPx))
    }
}

private enum class Gesture { TAP, DRAG, LONG_PRESS, PINCH, CANCEL }

private suspend fun PointerInputScope.timelineGestures(
    interaction: TimelineInteraction,
    frame: () -> TimelineFrame,
    actions: () -> TimelineActions,
    haptics: HapticFeedback,
    scope: CoroutineScope,
) {
    val decay = splineBasedDecay<Float>(this)
    fun finishScrub() {
        interaction.scrubUs = null
        actions().onScrubEnd()
    }

    fun fling(start: TimelineFrame, fromUs: Long, velocityPx: Float) {
        interaction.fling = scope.launch {
            val self = coroutineContext.job
            var lastUs = fromUs
            try {
                AnimationState(initialValue = 0f, initialVelocity = velocityPx).animateDecay(decay) {
                    val timeUs = (fromUs - start.scale.toUs(value)).coerceIn(0, start.durationUs)
                    if (timeUs != lastUs) {
                        lastUs = timeUs
                        interaction.scrubUs = timeUs
                        actions().onScrub(timeUs)
                    }
                    if (timeUs == 0L || timeUs == start.durationUs) cancelAnimation()
                }
            } finally {
                if (interaction.fling === self) {
                    interaction.fling = null
                    finishScrub()
                }
            }
        }
    }

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // A touch stops a fling where it is.
        interaction.fling?.let { job ->
            interaction.fling = null
            job.cancel()
            finishScrub()
        }
        val start = frame()
        val hit = start.hitTest(down.position)
        if (hit is Hit.OnHandle) {
            trimDrag(down, hit, interaction, frame, actions, haptics)
            return@awaitEachGesture
        }
        var position = down.position
        val gesture = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            awaitGestureKind(down) { position = it }
        } ?: Gesture.LONG_PRESS
        when (gesture) {
            Gesture.TAP -> when {
                hit is Hit.OnClip -> actions().onSelect(hit.clip.id.takeUnless { it == start.selectedClipId })
                start.selectedClipId != null -> actions().onSelect(null)
            }
            Gesture.DRAG -> scrubThenFling(down, position, frame(), interaction, actions, ::finishScrub, ::fling)
            Gesture.LONG_PRESS -> if (hit is Hit.OnClip) {
                liftDrag(down, hit.clip, interaction, frame, actions, haptics)
            } else {
                scrubThenFling(down, down.position, frame(), interaction, actions, ::finishScrub, ::fling)
            }
            Gesture.PINCH -> pinchZoom(interaction, frame, actions)
            Gesture.CANCEL -> Unit
        }
    }
}

/** Waits until the touch is clearly a tap, a drag or a pinch. */
private suspend fun AwaitPointerEventScope.awaitGestureKind(down: PointerInputChange, onPosition: (Offset) -> Unit): Gesture {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        change?.let { onPosition(it.position) }
        when {
            event.changes.count { it.pressed } > 1 -> return Gesture.PINCH
            change == null || change.isConsumed -> return Gesture.CANCEL
            !change.pressed -> return Gesture.TAP
            (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> return Gesture.DRAG
        }
    }
}

/** The content follows the finger, which moves the playhead; a quick release flings on. */
private suspend fun AwaitPointerEventScope.scrubThenFling(
    down: PointerInputChange,
    position: Offset,
    start: TimelineFrame,
    interaction: TimelineInteraction,
    actions: () -> TimelineActions,
    finishScrub: () -> Unit,
    fling: (TimelineFrame, Long, Float) -> Unit,
) {
    val tracker = VelocityTracker()
    tracker.addPointerInputChange(down)
    fun moveTo(x: Float) {
        val timeUs = (start.playheadUs - start.scale.toUs(x - down.position.x)).coerceIn(0, start.durationUs)
        if (timeUs != interaction.scrubUs) {
            interaction.scrubUs = timeUs
            actions().onScrub(timeUs)
        }
    }
    var velocity = 0f
    try {
        if (position != down.position) moveTo(position.x)
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPointerInputChange(change)
            if (!change.pressed) {
                velocity = tracker.calculateVelocity().x
                break
            }
            if (change.positionChange() != Offset.Zero) {
                moveTo(change.position.x)
                change.consume()
            }
        }
    } catch (cancelled: CancellationException) {
        if (interaction.scrubUs != null) finishScrub()
        throw cancelled
    }
    val fromUs = interaction.scrubUs ?: return
    if (abs(velocity) >= start.metrics.minFlingPx && start.durationUs > 0) fling(start, fromUs, velocity) else finishScrub()
}

/** Drags a trim handle: the change shows live and is reported once, on release. */
private suspend fun AwaitPointerEventScope.trimDrag(
    down: PointerInputChange,
    hit: Hit.OnHandle,
    interaction: TimelineInteraction,
    frame: () -> TimelineFrame,
    actions: () -> TimelineActions,
    haptics: HapticFeedback,
) {
    val clip = hit.clip
    val edgeUs = if (hit.edge == TrimEdge.START) clip.startUs else clip.startUs + clip.durationUs
    // Where on the handle the finger is, so the edge does not jump to the finger.
    val grabUs = frame().timeAt(down.position.x) - edgeUs
    var dragging = false
    var snapped = false
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!dragging && abs(change.position.x - down.position.x) <= viewConfiguration.touchSlop) continue
            dragging = true
            change.consume()
            val now = frame()
            val wantedUs = now.timeAt(change.position.x) - grabUs
            val targetUs = snapToPlayhead(wantedUs, now.playheadUs, now.scale, now.metrics.snapPx)
            val isSnapped = targetUs == now.playheadUs
            if (isSnapped && !snapped) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            snapped = isSnapped
            interaction.trim = TrimDrag(clip.id, hit.edge, targetUs - edgeUs)
        }
        val result = interaction.trim
        if (dragging && result != null && clip.clip.trimmedBy(result.edge, result.deltaUs, clip.asset) != clip.clip) {
            actions().onTrim(clip.id, result.edge, result.deltaUs)
        }
    } finally {
        interaction.trim = null
    }
}

/** A long-pressed clip follows the finger; dropping it past other clips' middles reorders. */
private suspend fun AwaitPointerEventScope.liftDrag(
    down: PointerInputChange,
    clip: ClipUi,
    interaction: TimelineInteraction,
    frame: () -> TimelineFrame,
    actions: () -> TimelineActions,
    haptics: HapticFeedback,
) {
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    interaction.lift = Lift(clip.id, 0f)
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: return
            if (!change.pressed) break
            change.consume()
            interaction.lift = Lift(clip.id, change.position.x - down.position.x)
        }
        val offsetPx = interaction.lift?.offsetPx ?: return
        val now = frame()
        val index = now.clips.indexOfFirst { it.id == clip.id }
        if (index < 0) return
        val toIndex = now.dropIndexFor(index, offsetPx)
        if (toIndex != index) actions().onMove(clip.id, toIndex)
    } finally {
        interaction.lift = null
    }
}

/** Zooms about the playhead while two fingers move; the new zoom is reported when they lift. */
private suspend fun AwaitPointerEventScope.pinchZoom(
    interaction: TimelineInteraction,
    frame: () -> TimelineFrame,
    actions: () -> TimelineActions,
) {
    var pxPerSecond = frame().scale.pxPerSecond
    interaction.pinchPxPerSecond = pxPerSecond
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.none { it.pressed }) break
        val zoom = event.calculateZoom()
        if (zoom != 1f) {
            pxPerSecond = TimelineScale(pxPerSecond).zoomedBy(zoom).pxPerSecond
            interaction.pinchPxPerSecond = pxPerSecond
        }
        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
    }
    actions().onZoom(pxPerSecond / density)
}

/** A clip as it is drawn: live trims applied, at its drawn start. */
private class ShownClip(val ui: ClipUi, val clip: Clip, val startUs: Long)

/**
 * The clips with a running trim applied: an end trim moves the clips after it, a start trim keeps
 * the clip's right edge where it is until the track closes up on release.
 */
private fun shownClips(clips: List<ClipUi>, trim: TrimDrag?): List<ShownClip> {
    var shiftUs = 0L
    return clips.map { ui ->
        val startUs = ui.startUs + shiftUs
        if (trim == null || trim.clipId != ui.id) return@map ShownClip(ui, ui.clip, startUs)
        val trimmed = ui.clip.trimmedBy(trim.edge, trim.deltaUs, ui.asset)
        val changeUs = trimmed.durationUs - ui.durationUs
        when (trim.edge) {
            TrimEdge.END -> {
                shiftUs += changeUs
                ShownClip(ui, trimmed, startUs)
            }
            TrimEdge.START -> ShownClip(ui, trimmed, startUs - changeUs)
        }
    }
}

/** A clip on screen: [left] and [right] are its edges, [boxLeft]..[boxRight] the part that is composed. */
private class PlacedClip(
    val shown: ShownClip,
    val number: Int,
    val left: Float,
    val right: Float,
    val boxLeft: Float,
    val boxRight: Float,
)

/** Position and size of a child, in pixels of its parent. */
private data class PxRect(val x: Float, val y: Float, val width: Float, val height: Float)

/** Places every child at the [PxRect] it carries as its layout id. */
private val PlaceAtRects = MeasurePolicy { measurables: List<Measurable>, constraints: Constraints ->
    val placeables = measurables.map { measurable ->
        val rect = measurable.layoutId as PxRect
        val width = rect.width.roundToInt().coerceAtLeast(0)
        val height = rect.height.roundToInt().coerceAtLeast(0)
        measurable.measure(Constraints.fixed(width, height)) to rect
    }
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeables.forEach { (placeable, rect) -> placeable.place(rect.x.roundToInt(), rect.y.roundToInt()) }
    }
}

@Composable
private fun ClipLayer(
    frame: TimelineFrame,
    interaction: TimelineInteraction,
    onSelect: (String?) -> Unit,
    modifier: Modifier,
) {
    val metrics = frame.metrics
    val trim = interaction.trim
    val lift = interaction.lift
    val shown = remember(frame.clips, trim) { shownClips(frame.clips, trim) }
    val windowStart = -metrics.marginPx
    val windowEnd = metrics.widthPx + metrics.marginPx
    val placed = shown.mapIndexedNotNull { index, clip ->
        val offsetPx = if (lift?.clipId == clip.ui.id) lift.offsetPx else 0f
        val left = frame.xOf(clip.startUs) + offsetPx
        val right = left + frame.scale.toPx(clip.clip.durationUs)
        if (right < windowStart || left > windowEnd) {
            null
        } else {
            PlacedClip(clip, number = index + 1, left, right, max(left, windowStart), min(right, windowEnd))
        }
    }
    // The lifted clip is drawn last, over the others.
    val ordered = if (lift == null) placed else placed.sortedBy { it.shown.ui.id == lift.clipId }
    val withHandles = placed.firstOrNull { it.shown.ui.id == frame.selectedClipId && !it.shown.ui.offline }?.takeIf { lift == null }
    val top = metrics.trackTopPx
    val height = metrics.trackHeightPx
    Layout(
        modifier = modifier,
        measurePolicy = PlaceAtRects,
        content = {
            ordered.forEach { clip ->
                key(clip.shown.ui.id) {
                    val id = clip.shown.ui.id
                    TimelineClip(
                        placed = clip,
                        frame = frame,
                        selected = id == frame.selectedClipId,
                        lifted = id == lift?.clipId,
                        onTap = { onSelect(id.takeUnless { it == frame.selectedClipId }) },
                        modifier = Modifier.layoutId(PxRect(clip.boxLeft, top, clip.boxRight - clip.boxLeft, height)),
                    )
                }
            }
            if (withHandles != null) {
                val id = withHandles.shown.ui.id
                val width = metrics.handleWidthPx
                if (withHandles.left - width <= windowEnd && withHandles.left >= windowStart) {
                    TrimHandle(TrimEdge.START, id, Modifier.layoutId(PxRect(withHandles.left - width, top, width, height)))
                }
                if (withHandles.right <= windowEnd && withHandles.right + width >= windowStart) {
                    TrimHandle(TrimEdge.END, id, Modifier.layoutId(PxRect(withHandles.right, top, width, height)))
                }
            }
            if (lift != null) {
                dropMarkerX(frame, lift)?.let { x ->
                    val width = with(LocalDensity.current) { 3.dp.toPx() }
                    Box(
                        Modifier
                            .layoutId(PxRect(x - width / 2, top - width, width, height + 2 * width))
                            .clip(RoundedCornerShape(2.dp))
                            .background(FrameflowTheme.colors.accent),
                    )
                }
            }
        },
    )
}

/** Where a lifted clip would land now: between the other clips, which keep their places until the drop. */
private fun dropMarkerX(frame: TimelineFrame, lift: Lift): Float? {
    val index = frame.clips.indexOfFirst { it.id == lift.clipId }
    if (index < 0) return null
    val others = frame.clips.filterIndexed { i, _ -> i != index }
    if (others.isEmpty()) return null
    val toIndex = frame.dropIndexFor(index, lift.offsetPx)
    val boundaryUs = if (toIndex < others.size) others[toIndex].startUs else others.last().let { it.startUs + it.durationUs }
    return frame.xOf(boundaryUs)
}

@Composable
private fun TimelineClip(
    placed: PlacedClip,
    frame: TimelineFrame,
    selected: Boolean,
    lifted: Boolean,
    onTap: () -> Unit,
    modifier: Modifier,
) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    val ui = placed.shown.ui
    val clip = placed.shown.clip
    val duration = TimeFormat.duration(clip.durationUs)
    val description = stringResource(
        if (ui.offline) R.string.editor_clip_description_offline else R.string.editor_clip_description,
        placed.number,
        duration,
    )
    val boxWidthPx = placed.boxRight - placed.boxLeft
    // The part of the box that is on screen, measured from the box's left edge.
    val shownFromPx = (0f - placed.boxLeft).coerceIn(0f, boxWidthPx)
    val shownToPx = (frame.metrics.widthPx - placed.boxLeft).coerceIn(shownFromPx, boxWidthPx)
    Box(
        modifier
            .testTag("timeline_clip_${ui.id}")
            .semantics {
                contentDescription = description
                this.selected = selected
                onClick { onTap(); true }
            }
            .then(if (lifted) Modifier.shadow(8.dp, shape).alpha(0.92f) else Modifier)
            .clip(shape)
            .background(colors.surface2),
    ) {
        if (ui.offline) {
            FfIconImage(
                FfIcons.Warning,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(((shownFromPx + shownToPx) / 2 - 10.dp.toPx()).roundToInt(), 0) }
                    .size(20.dp),
                tint = colors.textSecondary,
            )
        } else {
            Filmstrip(ui, clip, frame, fromPx = placed.boxLeft - placed.left, widthPx = boxWidthPx, Modifier.matchParentSize())
        }
        if (shownToPx - shownFromPx >= with(LocalDensity.current) { 40.dp.toPx() }) {
            // The clip's description already says this; the label is for the eye only.
            ClipLabel(
                duration = duration,
                speed = clip.speed,
                muted = ui.hasSound && clip.volume == 0f,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset { IntOffset(shownFromPx.roundToInt(), 0) }
                    .clearAndSetSemantics { },
            )
        }
        if (selected) Box(Modifier.matchParentSize().border(2.dp, colors.accent, shape))
    }
}

@Composable
private fun ClipLabel(duration: String, speed: Float, muted: Boolean, modifier: Modifier) {
    Row(
        modifier = modifier
            .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(duration, style = FrameflowTheme.typography.numeric, color = Color.White, maxLines = 1, softWrap = false)
        if (speed != 1f) {
            Text(
                " · " + speedLabel(speed),
                style = FrameflowTheme.typography.numeric,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (muted) {
            FfIconImage(
                FfIcons.VolumeOff,
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).size(12.dp),
                tint = Color.White,
            )
        }
    }
}

/** The frames of the part of [clip] that is composed, from [fromPx] (clip-local) for [widthPx]. */
@Composable
private fun Filmstrip(ui: ClipUi, clip: Clip, frame: TimelineFrame, fromPx: Float, widthPx: Float, modifier: Modifier) {
    val metrics = frame.metrics
    val tiles = filmstripTiles(clip, frame.scale, metrics.tileWidthPx, fromPx, fromPx + widthPx)
    val tileWidth = metrics.tileWidthPx.roundToInt()
    val tileHeight = metrics.trackHeightPx.roundToInt()
    Layout(
        modifier = modifier,
        measurePolicy = PlaceAtRects,
        content = {
            tiles.forEach { tile ->
                key(tile.index) {
                    val tileModifier = Modifier
                        .layoutId(PxRect(tile.startPx - fromPx, 0f, tile.widthPx, metrics.trackHeightPx))
                        .testTag("timeline_frame")
                    if (ui.kind == MediaKind.VIDEO) {
                        val request = remember(ui.uri, tile.sourceTimeUs, tileWidth, tileHeight) {
                            VideoFrameRequest(ui.uri, tile.sourceTimeUs, tileWidth, tileHeight)
                        }
                        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = tileModifier)
                    } else {
                        MediaThumbnail(
                            uri = ui.uri,
                            kind = ui.kind,
                            rotationDegrees = ui.rotationDegrees,
                            sizePx = max(tileWidth, tileHeight),
                            modifier = tileModifier,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun TrimHandle(edge: TrimEdge, clipId: String, modifier: Modifier) {
    val colors = FrameflowTheme.colors
    val shape = if (edge == TrimEdge.START) {
        RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
    } else {
        RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
    }
    Box(
        modifier
            .testTag(if (edge == TrimEdge.START) "trim_start_$clipId" else "trim_end_$clipId")
            .clip(shape)
            .background(colors.accent),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 2.dp, height = 18.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(colors.onAccent),
        )
    }
}

/** Time marks, as far apart as the zoom allows; only those on screen are drawn. */
@Composable
private fun Ruler(frame: TimelineFrame, modifier: Modifier) {
    val colors = FrameflowTheme.colors
    val measurer = rememberTextMeasurer()
    val style = FrameflowTheme.typography.caption.copy(color = colors.textTertiary)
    val spacingPx = with(LocalDensity.current) { RulerLabelSpacing.toPx() }
    val stepUs = rulerStepUs(frame.scale, spacingPx)
    Canvas(modifier) {
        val fromUs = frame.timeAt(-frame.metrics.marginPx).coerceAtLeast(0)
        val toUs = min(frame.timeAt(size.width + frame.metrics.marginPx), frame.durationUs)
        val tick = 6.dp.toPx()
        var markUs = fromUs / stepUs * stepUs
        while (markUs <= toUs) {
            val x = frame.xOf(markUs)
            drawLine(colors.hairline, Offset(x, size.height - tick), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            drawText(measurer.measure(rulerLabel(markUs, stepUs), style), topLeft = Offset(x + 3.dp.toPx(), 0f))
            val halfUs = markUs + stepUs / 2
            if (halfUs <= toUs) {
                drawCircle(colors.hairline, radius = 1.dp.toPx(), center = Offset(frame.xOf(halfUs), size.height - tick / 2))
            }
            markUs += stepUs
        }
    }
}

private fun rulerLabel(us: Long, stepUs: Long): String {
    val whole = TimeFormat.duration(us)
    return if (stepUs >= 1_000_000) whole else "$whole.${us % 1_000_000 / 100_000}"
}

@Composable
private fun Playhead(modifier: Modifier) {
    val color = FrameflowTheme.colors.textPrimary
    Canvas(modifier) {
        val x = size.width / 2f
        drawLine(color, Offset(x, 4.dp.toPx()), Offset(x, size.height), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color, radius = 4.dp.toPx(), center = Offset(x, 4.dp.toPx()))
    }
}

@Composable
private fun AddButton(onClick: () -> Unit, modifier: Modifier) {
    val colors = FrameflowTheme.colors
    val label = stringResource(R.string.editor_add_media)
    Box(
        modifier
            .size(AddTarget)
            .testTag("timeline_add")
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(AddButtonSize)
                .clip(FrameflowTheme.shapes.small)
                .background(colors.primaryButton),
            contentAlignment = Alignment.Center,
        ) {
            FfIconImage(FfIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.onPrimaryButton)
        }
    }
}
