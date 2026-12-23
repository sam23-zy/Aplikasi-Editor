package com.frameflow.studio.feature.editor.timeline

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.audio.Waveform
import com.frameflow.studio.core.model.KEYFRAME_TOLERANCE_US
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.trimmedBy
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.LaneItemUi
import com.frameflow.studio.feature.editor.LaneUi
import com.frameflow.studio.feature.editor.R
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private val RulerHeight = 22.dp
private val TrackGap = 6.dp
private val BottomSpace = 10.dp

private val TileWidth = 44.dp
private val HandleWidth = 16.dp

/** How far past a handle a touch still takes it. */
private val HandleReach = 12.dp

/** A dragged edge or item closer than this to a snap target lands on it. */
private val SnapDistance = 10.dp

/** A transition marker's size, and how far to each side of its boundary a tap opens it. */
private val MarkerSize = 20.dp
private val MarkerReach = 20.dp

/** A keyframe diamond's size, how far its centre sits above its lane's foot, and how far from it a tap takes it. */
private val KeyframeSize = 8.dp
private val KeyframeInset = 6.dp
private val KeyframeReach = 12.dp

/** Items this far outside the screen are composed too, so frames are ready when they scroll in. */
private val OffscreenMargin = 64.dp
private val RulerLabelSpacing = 72.dp
private val MinFlingVelocity = 150.dp
private val AddTarget = 48.dp
private val AddButtonSize = 36.dp

/**
 * The project's lanes under a playhead fixed in the middle: the main track with its frames, and
 * above and below it the captions, titles, overlays and sound. Dragging sideways scrubs (and a
 * fling carries on), dragging up or down scrolls the lanes when they do not all fit under the
 * fixed ruler, pinching zooms, a tap selects or deselects an item, and a tap on a lane's gutter
 * mutes or hides the lane. A marker sits on each boundary between main clips that can hold a
 * transition, and a tap on it opens the transition there. The selected item's handles trim it
 * with the result shown live and reported on release; its keyframes ([keyframeTimesUs]) show as
 * diamonds along its foot, and a tap on one moves the playhead to it. A long press lifts a main clip so it can be dropped between the others, or
 * a lane item so it can be carried along its lane and onto another of its kind. Trims and moves
 * snap to the playhead, zero, the end, main clip boundaries and other items' edges within
 * [SnapDistance]. Only what is on screen is composed, so a two-hour project costs no more than a
 * short one.
 *
 * [lanes] come in screen order with the main lane among them (one is put in when it is missing);
 * [clips] are the main lane's. [dpPerSecond] is the saved zoom; 0 fits the whole project in the
 * width. The timeline is as tall as its lanes, but no taller than [maxHeight]. The marker before
 * [openTransitionId], whose transition is open in its panel, shows as selected.
 */
@Composable
internal fun TimelineView(
    clips: List<ClipUi>,
    lanes: List<LaneUi>,
    waveforms: Map<String, Waveform>,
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
    onMoveItem: (String, Long, String?) -> Unit,
    onTrimItem: (String, TrimEdge, Long) -> Unit,
    onSetTrackOff: (String, Boolean) -> Unit,
    onAddMedia: () -> Unit,
    onOpenTransition: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Unspecified,
    openTransitionId: String? = null,
    keyframeTimesUs: List<Long> = emptyList(),
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interaction = remember { TimelineInteraction() }
    // A pinch shows its zoom at once; the saved zoom takes over once it arrives.
    LaunchedEffect(dpPerSecond) { interaction.pinchPxPerSecond = null }
    val actions by rememberUpdatedState(
        TimelineActions(onScrub, onScrubEnd, onZoom, onSelect, onTrim, onMove, onMoveItem, onTrimItem, onSetTrackOff, onOpenTransition),
    )
    val playheadLabel = stringResource(R.string.editor_playhead)
    val shownLanes = remember(lanes) { withMainLane(lanes) }
    val chrome = RulerHeight + TrackGap + BottomSpace
    val naturalHeight = chrome + lanesHeight(shownLanes).dp
    // However little room there is, the main lane fits.
    val height = if (maxHeight.isSpecified) naturalHeight.coerceAtMost(maxHeight.coerceAtLeast(chrome + MAIN_LANE_DP.dp)) else naturalHeight

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .testTag("timeline"),
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val viewportPx = constraints.maxHeight - with(density) { RulerHeight.toPx() }
        val metrics = remember(density, widthPx) { density.timelineMetrics(widthPx) }
        val layout = remember(density, shownLanes, viewportPx) { density.laneLayout(shownLanes, viewportPx) }
        val frame = TimelineFrame(
            clips = clips,
            lanes = layout,
            waveforms = waveforms,
            selectedClipId = selectedClipId,
            openTransitionId = openTransitionId,
            keyframeTimesUs = keyframeTimesUs,
            playheadUs = interaction.scrubUs ?: playheadUs,
            durationUs = durationUs.coerceAtLeast(0),
            scale = timelineScale(interaction.pinchPxPerSecond, dpPerSecond, density.density, durationUs, widthPx),
            metrics = metrics,
            scrollPx = layout.clampScroll(interaction.scrollPx ?: layout.scrollShowingMain()),
        )
        val currentFrame by rememberUpdatedState(frame)
        // The selected item's lane scrolls into view: a title just added, say, above the main lane.
        LaunchedEffect(selectedClipId) {
            val now = currentFrame
            val index = now.lanes.laneOf(selectedClipId, now.clips) ?: return@LaunchedEffect
            interaction.scrollPx = now.lanes.revealing(index, now.scrollPx)
        }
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
            Lanes(
                frame = frame,
                interaction = interaction,
                onSelect = { actions.onSelect(it) },
                onSetTrackOff = { trackId, off -> actions.onSetTrackOff(trackId, off) },
                onOpenTransition = { actions.onOpenTransition(it) },
                onScrollTo = { interaction.scrollPx = currentFrame.lanes.clampScroll(it) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = RulerHeight)
                    .clipToBounds(),
            )
            KeyframeDiamonds(
                frame = frame,
                interaction = interaction,
                onGoTo = { timeUs ->
                    actions.onScrub(timeUs)
                    actions.onScrubEnd()
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = RulerHeight)
                    .clipToBounds(),
            )
        }
        Playhead(Modifier.matchParentSize())
        // The add button rides at the end of the main lane, under the ruler.
        Box(
            Modifier
                .matchParentSize()
                .padding(top = RulerHeight)
                .clipToBounds(),
        ) {
            AddButton(
                onClick = onAddMedia,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 4.dp)
                    .offset {
                        val main = currentFrame.lanes
                        val y = main.mainTopPx - currentFrame.scrollPx + (main.mainHeightPx - AddTarget.toPx()) / 2
                        IntOffset(0, y.roundToInt())
                    },
            )
        }
    }
}

/** [lanes] with a main lane, which is put in after the captions, titles and overlays when missing. */
private fun withMainLane(lanes: List<LaneUi>): List<LaneUi> {
    if (lanes.any { it.kind == TrackKind.MAIN }) return lanes
    val firstSound = lanes.indexOfFirst { it.kind == TrackKind.AUDIO }.let { if (it < 0) lanes.size else it }
    return lanes.toMutableList().apply { add(firstSound, LaneUi(trackId = "", kind = TrackKind.MAIN, off = false, items = emptyList())) }
}

/** A lane of a track: one put in for drawing has no track, so nothing to mute or hide. */
internal val LaneUi.hasGutter: Boolean get() = trackId.isNotEmpty()

/** Gesture state that lives only while a finger is down or a fling runs. */
@Stable
internal class TimelineInteraction {
    /** The zoom while pinching, until the saved zoom catches up. */
    var pinchPxPerSecond by mutableStateOf<Float?>(null)

    /** The playhead while scrubbing or flinging. */
    var scrubUs by mutableStateOf<Long?>(null)
    var trim by mutableStateOf<TrimDrag?>(null)
    var lift by mutableStateOf<Lift?>(null)

    /** A lane item being trimmed by a handle, or carried after a long press. */
    var itemTrim by mutableStateOf<TrimDrag?>(null)
    var itemLift by mutableStateOf<ItemLift?>(null)

    /** How far the lanes are scrolled up; null until they are first scrolled, which shows the main lane. */
    var scrollPx by mutableStateOf<Float?>(null)
    var fling: Job? = null
    var lanesFling: Job? = null
}

internal data class TrimDrag(val clipId: String, val edge: TrimEdge, val deltaUs: Long)

internal data class Lift(val clipId: String, val offsetPx: Float)

/** A lane item carried to [startUs] on lane [trackId], where it is drawn until the drop. */
internal data class ItemLift(val item: LaneItemUi, val startUs: Long, val trackId: String)

private class TimelineActions(
    val onScrub: (Long) -> Unit,
    val onScrubEnd: () -> Unit,
    val onZoom: (Float) -> Unit,
    val onSelect: (String?) -> Unit,
    val onTrim: (String, TrimEdge, Long) -> Unit,
    val onMove: (String, Int) -> Unit,
    val onMoveItem: (String, Long, String?) -> Unit,
    val onTrimItem: (String, TrimEdge, Long) -> Unit,
    val onSetTrackOff: (String, Boolean) -> Unit,
    val onOpenTransition: (String) -> Unit,
)

internal class TimelineMetrics(
    val widthPx: Float,
    /** Where the lanes' window starts, under the ruler. */
    val lanesTopPx: Float,
    val mainHeightPx: Float,
    val tileWidthPx: Float,
    val handleWidthPx: Float,
    val handleReachPx: Float,
    val marginPx: Float,
    val snapPx: Float,
    val minFlingPx: Float,
    val markerPx: Float,
    val markerReachPx: Float,
    val keyframePx: Float,
    val keyframeInsetPx: Float,
    val keyframeReachPx: Float,
) {
    val centrePx: Float get() = widthPx / 2f
}

private fun Density.timelineMetrics(widthPx: Float) = TimelineMetrics(
    widthPx = widthPx,
    lanesTopPx = RulerHeight.toPx(),
    mainHeightPx = MAIN_LANE_DP.dp.toPx(),
    tileWidthPx = TileWidth.toPx(),
    handleWidthPx = HandleWidth.toPx(),
    handleReachPx = HandleReach.toPx(),
    marginPx = OffscreenMargin.toPx(),
    snapPx = SnapDistance.toPx(),
    minFlingPx = MinFlingVelocity.toPx(),
    markerPx = MarkerSize.toPx(),
    markerReachPx = MarkerReach.toPx(),
    keyframePx = KeyframeSize.toPx(),
    keyframeInsetPx = KeyframeInset.toPx(),
    keyframeReachPx = KeyframeReach.toPx(),
)

/**
 * Where each lane is, in pixels from the top of the lanes' scrolling content, which starts under
 * the ruler with a small gap and ends with a little space under the last lane.
 */
internal class LaneLayout(
    val lanes: List<LaneUi>,
    val topsPx: FloatArray,
    val heightsPx: FloatArray,
    val viewportPx: Float,
    val gutterPx: Float,
    private val topSpacePx: Float,
    private val bottomSpacePx: Float,
    contentPx: Float,
) {
    private val mainIndex = lanes.indexOfFirst { it.kind == TrackKind.MAIN }
    val maxScrollPx: Float = (contentPx - viewportPx).coerceAtLeast(0f)
    val mainTopPx: Float get() = topsPx.getOrElse(mainIndex) { topSpacePx }
    val mainHeightPx: Float get() = heightsPx.getOrElse(mainIndex) { 0f }

    fun clampScroll(px: Float): Float = px.coerceIn(0f, maxScrollPx)

    /** The scroll that shows the main lane whole with as many lanes above it as fit. */
    fun scrollShowingMain(): Float = mainTopPx + mainHeightPx + bottomSpacePx - viewportPx

    /** [scrollPx], moved as little as it takes to show lane [index] whole. */
    fun revealing(index: Int, scrollPx: Float): Float {
        val top = topsPx[index] - topSpacePx
        val bottom = topsPx[index] + heightsPx[index] + bottomSpacePx
        return clampScroll(
            when {
                top < scrollPx -> top
                bottom > scrollPx + viewportPx -> bottom - viewportPx
                else -> scrollPx
            },
        )
    }

    /** The lane at [contentY], from the top of the content; null in the gaps. */
    fun laneAt(contentY: Float): Int? = topsPx.indices.firstOrNull { contentY >= topsPx[it] && contentY <= topsPx[it] + heightsPx[it] }

    /** The lane holding item [itemId]: [mainClips] are the main lane's. */
    fun laneOf(itemId: String?, mainClips: List<ClipUi>): Int? {
        itemId ?: return null
        if (mainClips.any { it.id == itemId }) return mainIndex.takeIf { it >= 0 }
        return lanes.indexOfFirst { lane -> lane.items.any { it.id == itemId } }.takeIf { it >= 0 }
    }
}

private fun Density.laneLayout(lanes: List<LaneUi>, viewportPx: Float): LaneLayout {
    val topSpace = TrackGap.toPx()
    val tops = laneTops(lanes)
    return LaneLayout(
        lanes = lanes,
        topsPx = FloatArray(lanes.size) { topSpace + tops[it].dp.toPx() },
        heightsPx = FloatArray(lanes.size) { laneHeight(lanes[it].kind).dp.toPx() },
        viewportPx = viewportPx,
        gutterPx = GUTTER_DP.dp.toPx(),
        topSpacePx = topSpace,
        bottomSpacePx = BottomSpace.toPx(),
        contentPx = topSpace + lanesHeight(lanes).dp.toPx() + BottomSpace.toPx(),
    )
}

private fun timelineScale(pinchPx: Float?, dpPerSecond: Float, density: Float, durationUs: Long, widthPx: Float): TimelineScale =
    when {
        pinchPx != null -> TimelineScale(pinchPx)
        dpPerSecond > 0f -> TimelineScale(
            (dpPerSecond * density).coerceIn(TimelineScale.MIN_PX_PER_SECOND, TimelineScale.MAX_PX_PER_SECOND),
        )
        else -> TimelineScale.fitting(durationUs, widthPx)
    }

internal sealed interface Hit {
    data object Empty : Hit

    class OnClip(val clip: ClipUi) : Hit

    class OnHandle(val clip: ClipUi, val edge: TrimEdge) : Hit

    class OnItem(val item: LaneItemUi) : Hit

    class OnItemHandle(val item: LaneItemUi, val edge: TrimEdge) : Hit

    class OnGutter(val lane: LaneUi) : Hit

    /** On the transition marker of the boundary before main clip [clipId], over the clip [under]. */
    class OnBoundary(val clipId: String, val under: ClipUi?) : Hit

    /** On the selected item's keyframe at [timeUs], over what [under] says is there. */
    class OnKeyframe(val timeUs: Long, val under: Hit) : Hit
}

/** The line along the selected item's lane foot its keyframe diamonds are centred on, in the lanes' window, and the item's [span]. */
internal class KeyframeRow(val centreY: Float, val span: LongRange)

/**
 * The selected item's keyframes, as diamonds along its lane's foot; the one at the playhead is
 * filled with the accent. Taps reach them through the timeline's gestures ([TimelineFrame.hitTest]);
 * TalkBack clicks them, which [onGoTo]es their time. They are left out while the item is trimmed
 * or carried, as they would not keep up.
 */
@Composable
private fun KeyframeDiamonds(frame: TimelineFrame, interaction: TimelineInteraction, onGoTo: (Long) -> Unit, modifier: Modifier) {
    val row = frame.keyframeRow() ?: return
    val selected = frame.selectedClipId
    val busy = interaction.trim?.clipId == selected || interaction.lift?.clipId == selected ||
        interaction.itemTrim?.clipId == selected || interaction.itemLift?.item?.id == selected
    if (busy) return
    val colors = FrameflowTheme.colors
    val size = frame.metrics.keyframePx
    Layout(
        modifier = modifier,
        measurePolicy = PlaceAtRects,
        content = {
            for (timeUs in frame.keyframeTimesUs) {
                val x = frame.xOf(timeUs)
                // Off screen it is not composed.
                if (x < -size || x > frame.metrics.widthPx + size) continue
                key(timeUs) {
                    val description = stringResource(R.string.editor_keyframe_at, TimeFormat.duration(timeUs))
                    val atPlayhead = abs(timeUs - frame.playheadUs) <= KEYFRAME_TOLERANCE_US
                    Canvas(
                        Modifier
                            .layoutId(PxRect(x - size / 2, row.centreY - size / 2, size, size))
                            .testTag("keyframe_$timeUs")
                            .semantics {
                                contentDescription = description
                                onClick {
                                    onGoTo(timeUs)
                                    true
                                }
                            },
                    ) {
                        val diamond = Path().apply {
                            moveTo(this@Canvas.size.width / 2, 0f)
                            lineTo(this@Canvas.size.width, this@Canvas.size.height / 2)
                            lineTo(this@Canvas.size.width / 2, this@Canvas.size.height)
                            lineTo(0f, this@Canvas.size.height / 2)
                            close()
                        }
                        drawPath(diamond, if (atPlayhead) colors.accent else colors.textPrimary)
                        // A dark edge keeps it clear on any frame.
                        drawPath(diamond, colors.scrim, style = Stroke(width = 1.dp.toPx()))
                    }
                }
            }
        },
    )
}

/** The timeline as it is drawn now: where every time and lane is on screen, and what a touch lands on. */
internal class TimelineFrame(
    val clips: List<ClipUi>,
    val lanes: LaneLayout,
    val waveforms: Map<String, Waveform>,
    val selectedClipId: String?,
    val openTransitionId: String?,
    /** Timeline times of the selected item's keyframes. */
    val keyframeTimesUs: List<Long>,
    val playheadUs: Long,
    val durationUs: Long,
    val scale: TimelineScale,
    val metrics: TimelineMetrics,
    val scrollPx: Float,
) {
    /** Where each main clip is drawn: back to back, through transitions. */
    private val mainSpans: List<LongRange> by lazy(LazyThreadSafetyMode.NONE) { mainClipSpans(clips.map { it.clip }) }

    /** The boundaries a tap opens the transition of; MainLane draws their markers from the clips as shown. */
    private val markers: List<BoundaryMarker> by lazy(LazyThreadSafetyMode.NONE) {
        boundaryMarkers(clips.map { it.clip }, mainSpans, selectedClipId, ::xOf, metrics.markerPx, metrics.markerReachPx)
    }

    /** Whether the lanes are taller than their window. */
    val canScroll: Boolean get() = lanes.maxScrollPx > 0f

    /** Screen x of timeline time [us]; worked out from the playhead so long projects keep their precision. */
    fun xOf(us: Long): Float = metrics.centrePx + scale.toPx(us - playheadUs)

    fun timeAt(x: Float): Long = playheadUs + scale.toUs(x - metrics.centrePx)

    fun hitTest(position: Offset): Hit {
        val hit = hitItems(position)
        if (hit is Hit.OnGutter) return hit
        return keyframeAt(position)?.let { Hit.OnKeyframe(it, under = hit) } ?: hit
    }

    /**
     * Where the selected item's keyframe diamonds sit, in the lanes' window: the centre line along
     * its lane's foot, and the span of the item they are kept within. Null without one on screen.
     */
    fun keyframeRow(): KeyframeRow? {
        if (keyframeTimesUs.isEmpty()) return null
        val index = lanes.laneOf(selectedClipId, clips) ?: return null
        val span = clips.firstOrNull { it.id == selectedClipId }?.let { it.startUs..it.startUs + it.durationUs }
            ?: lanes.lanes[index].items.firstOrNull { it.id == selectedClipId }?.let { it.startUs..it.endUs }
            ?: return null
        val y = lanes.topsPx[index] - scrollPx + lanes.heightsPx[index] - metrics.keyframeInsetPx
        return KeyframeRow(y, span)
    }

    /**
     * The selected item's keyframe whose diamond [position] is on or near. Only within the item, so
     * its trim handles just outside it stay where they were.
     */
    private fun keyframeAt(position: Offset): Long? {
        val row = keyframeRow() ?: return null
        val reach = metrics.keyframeReachPx
        if (abs(position.y - metrics.lanesTopPx - row.centreY) > reach) return null
        if (position.x < xOf(row.span.first) || position.x > xOf(row.span.last)) return null
        val nearest = keyframeTimesUs.minByOrNull { abs(xOf(it) - position.x) } ?: return null
        return nearest.takeIf { abs(xOf(it) - position.x) <= reach }
    }

    private fun hitItems(position: Offset): Hit {
        if (position.y < metrics.lanesTopPx) return Hit.Empty
        val index = lanes.laneAt(position.y - metrics.lanesTopPx + scrollPx) ?: return Hit.Empty
        val lane = lanes.lanes[index]
        if (position.x <= lanes.gutterPx && lane.hasGutter) return Hit.OnGutter(lane)
        if (lane.kind == TrackKind.MAIN) return hitMain(position)
        val selected = lane.items.firstOrNull { it.id == selectedClipId }?.takeUnless { it.offline }
        if (selected != null) {
            handleAt(xOf(selected.startUs), xOf(selected.endUs), position.x)?.let { return Hit.OnItemHandle(selected, it) }
        }
        return lane.items.itemAt(timeAt(position.x))?.let(Hit::OnItem) ?: Hit.Empty
    }

    private fun hitMain(position: Offset): Hit {
        val selectedIndex = clips.indexOfFirst { it.id == selectedClipId }
        val selected = clips.getOrNull(selectedIndex)?.takeUnless { it.offline }
        if (selected != null) {
            val edge = handleAt(xOf(mainSpans[selectedIndex].first), xOf(mainSpans[selectedIndex].last + 1), position.x)
            if (edge != null) return Hit.OnHandle(selected, edge)
        }
        val timeUs = timeAt(position.x)
        val under = clips.getOrNull(mainSpans.indexOfFirst { timeUs in it })
        markers.firstOrNull { abs(position.x - it.x) <= it.reachPx }?.let { return Hit.OnBoundary(it.clipId, under) }
        return if (under == null) Hit.Empty else Hit.OnClip(under)
    }

    /**
     * The handle at screen [x] of an item drawn from [left] to [right]: the handles sit just outside
     * its edges, and on a tiny item the nearer one wins.
     */
    private fun handleAt(left: Float, right: Float, x: Float): TrimEdge? {
        val width = metrics.handleWidthPx
        val reach = metrics.handleReachPx
        val onStart = x >= left - width - reach && x <= left + reach
        val onEnd = x >= right - reach && x <= right + width + reach
        if (!onStart && !onEnd) return null
        val startIsNearer = abs(x - (left - width / 2)) <= abs(x - (right + width / 2))
        return if (onStart && (!onEnd || startIsNearer)) TrimEdge.START else TrimEdge.END
    }

    /** How far from a snap target, in time, a dragged edge or item lands on it. */
    val snapUs: Long get() = scale.toUs(metrics.snapPx)

    /** What a moved or trimmed lane item, [movingId], snaps to: see [snapTargets]. */
    fun laneSnapTargets(movingId: String): List<Long> = snapTargets(lanes.lanes, mainSpans, playheadUs, durationUs, movingId)

    /**
     * What a trimmed main clip's edge snaps to: the playhead, zero and the lanes' items. The main
     * track is packed, so its boundaries and its end move with the trim and are no targets.
     */
    fun mainTrimTargets(clipId: String): List<Long> = snapTargets(lanes.lanes, emptyList(), playheadUs, lengthUs = 0, movingId = clipId)

    /** The lane of [kind] nearest to screen y [y]: the one under it, else the closest above or below. */
    fun laneOfKindNear(kind: TrackKind, y: Float): LaneUi? {
        val contentY = y - metrics.lanesTopPx + scrollPx
        return lanes.lanes.indices
            .filter { lanes.lanes[it].kind == kind && lanes.lanes[it].hasGutter }
            .minByOrNull { index ->
                val top = lanes.topsPx[index]
                val bottom = top + lanes.heightsPx[index]
                when {
                    contentY < top -> top - contentY
                    contentY > bottom -> contentY - bottom
                    else -> 0f
                }
            }
            ?.let { lanes.lanes[it] }
    }

    /** Where the main clip at [index] lands when dropped [offsetPx] from where it is. */
    fun dropIndexFor(index: Int, offsetPx: Float): Int {
        val clip = clips[index]
        return dropIndex(clips.map { it.clip }, index, clip.startUs + clip.durationUs / 2 + scale.toUs(offsetPx))
    }
}

private enum class Gesture { TAP, DRAG, SCROLL, LONG_PRESS, PINCH, CANCEL }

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

    fun flingLanes(fromPx: Float, velocityPx: Float) {
        interaction.lanesFling = scope.launch {
            val self = coroutineContext.job
            try {
                AnimationState(initialValue = 0f, initialVelocity = velocityPx).animateDecay(decay) {
                    val wanted = fromPx + value
                    val scrollPx = frame().lanes.clampScroll(wanted)
                    interaction.scrollPx = scrollPx
                    if (scrollPx != wanted) cancelAnimation()
                }
            } finally {
                if (interaction.lanesFling === self) interaction.lanesFling = null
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
        interaction.lanesFling?.let { job ->
            interaction.lanesFling = null
            job.cancel()
        }
        val start = frame()
        val hit = start.hitTest(down.position)
        if (hit is Hit.OnHandle) {
            trimDrag(down, hit, interaction, frame, actions, haptics)
            return@awaitEachGesture
        }
        if (hit is Hit.OnItemHandle) {
            itemTrimDrag(down, hit, interaction, frame, actions, haptics)
            return@awaitEachGesture
        }
        var position = down.position
        val gesture = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            awaitGestureKind(down, canScroll = start.canScroll) { position = it }
        } ?: Gesture.LONG_PRESS
        when (gesture) {
            Gesture.TAP -> when {
                // The playhead goes to it; the item stays selected.
                hit is Hit.OnKeyframe -> {
                    actions().onScrub(hit.timeUs)
                    actions().onScrubEnd()
                }
                hit is Hit.OnGutter -> actions().onSetTrackOff(hit.lane.trackId, !hit.lane.off)
                hit is Hit.OnBoundary -> actions().onOpenTransition(hit.clipId)
                hit is Hit.OnClip -> actions().onSelect(hit.clip.id.takeUnless { it == start.selectedClipId })
                hit is Hit.OnItem -> actions().onSelect(hit.item.id.takeUnless { it == start.selectedClipId })
                start.selectedClipId != null -> actions().onSelect(null)
            }
            Gesture.DRAG -> scrubThenFling(down, position, frame(), interaction, actions, ::finishScrub, ::fling)
            Gesture.SCROLL -> scrollLanes(down, position, frame(), interaction, ::flingLanes)
            // Held, a keyframe's diamond lifts the item it is on, as anywhere else on it.
            Gesture.LONG_PRESS -> when (val held = if (hit is Hit.OnKeyframe) hit.under else hit) {
                is Hit.OnClip -> liftDrag(down, held.clip, interaction, frame, actions, haptics)
                // A marker opens on a tap; held, the clip under it is lifted as anywhere else on it.
                is Hit.OnBoundary -> {
                    val under = held.under
                    if (under != null) {
                        liftDrag(down, under, interaction, frame, actions, haptics)
                    } else {
                        scrubThenFling(down, down.position, frame(), interaction, actions, ::finishScrub, ::fling)
                    }
                }
                is Hit.OnItem -> liftItem(down, held.item, interaction, frame, actions, haptics)
                else -> scrubThenFling(down, down.position, frame(), interaction, actions, ::finishScrub, ::fling)
            }
            Gesture.PINCH -> pinchZoom(interaction, frame, actions)
            Gesture.CANCEL -> Unit
        }
    }
}

/** Waits until the touch is clearly a tap, a drag sideways, a drag up or down (when the lanes scroll) or a pinch. */
private suspend fun AwaitPointerEventScope.awaitGestureKind(
    down: PointerInputChange,
    canScroll: Boolean,
    onPosition: (Offset) -> Unit,
): Gesture {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        change?.let { onPosition(it.position) }
        when {
            event.changes.count { it.pressed } > 1 -> return Gesture.PINCH
            change == null || change.isConsumed -> return Gesture.CANCEL
            !change.pressed -> return Gesture.TAP
            else -> {
                val travel = change.position - down.position
                if (travel.getDistance() > viewConfiguration.touchSlop) {
                    return if (canScroll && abs(travel.y) > abs(travel.x)) Gesture.SCROLL else Gesture.DRAG
                }
            }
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

/** The lanes follow the finger up and down; a quick release flings on. */
private suspend fun AwaitPointerEventScope.scrollLanes(
    down: PointerInputChange,
    position: Offset,
    start: TimelineFrame,
    interaction: TimelineInteraction,
    fling: (Float, Float) -> Unit,
) {
    val tracker = VelocityTracker()
    tracker.addPointerInputChange(down)
    fun moveTo(y: Float) {
        interaction.scrollPx = start.lanes.clampScroll(start.scrollPx - (y - down.position.y))
    }
    moveTo(position.y)
    var velocity = 0f
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: break
        tracker.addPointerInputChange(change)
        if (!change.pressed) {
            velocity = tracker.calculateVelocity().y
            break
        }
        if (change.positionChange() != Offset.Zero) {
            moveTo(change.position.y)
            change.consume()
        }
    }
    val fromPx = interaction.scrollPx ?: return
    // The content moves with the finger, so the scroll runs against it.
    if (abs(velocity) >= start.metrics.minFlingPx) fling(fromPx, -velocity)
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
    val start = frame()
    // Where on the handle the finger is, so the edge does not jump to the finger.
    val grabUs = start.timeAt(down.position.x) - edgeUs
    val targets = start.mainTrimTargets(clip.id)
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
            val targetUs = snapEdge(wantedUs, targets, now.snapUs)
            val isSnapped = targetUs != wantedUs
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

/**
 * Drags a lane item's trim handle: the edge follows the finger, snapping, within the item's
 * neighbours and source and keeping [MIN_CLIP_US]; the trim shows live and is reported on release.
 */
private suspend fun AwaitPointerEventScope.itemTrimDrag(
    down: PointerInputChange,
    hit: Hit.OnItemHandle,
    interaction: TimelineInteraction,
    frame: () -> TimelineFrame,
    actions: () -> TimelineActions,
    haptics: HapticFeedback,
) {
    val item = hit.item
    val edgeUs = if (hit.edge == TrimEdge.START) item.startUs else item.endUs
    val start = frame()
    val grabUs = start.timeAt(down.position.x) - edgeUs
    val targets = start.laneSnapTargets(item.id)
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
            val targetUs = snapEdge(wantedUs, targets, now.snapUs)
            val isSnapped = targetUs != wantedUs
            if (isSnapped && !snapped) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            snapped = isSnapped
            interaction.itemTrim = TrimDrag(item.id, hit.edge, item.trimmedEdgeUs(hit.edge, targetUs) - edgeUs)
        }
        val result = interaction.itemTrim
        if (dragging && result != null && result.deltaUs != 0L) actions().onTrimItem(item.id, result.edge, result.deltaUs)
    } finally {
        interaction.itemTrim = null
    }
}

/**
 * A long-pressed lane item follows the finger along the timeline, snapping, and onto the lane of
 * its kind nearest the finger; the drop moves it there, and the model settles where it fits.
 */
private suspend fun AwaitPointerEventScope.liftItem(
    down: PointerInputChange,
    item: LaneItemUi,
    interaction: TimelineInteraction,
    frame: () -> TimelineFrame,
    actions: () -> TimelineActions,
    haptics: HapticFeedback,
) {
    val start = frame()
    val kind = start.lanes.lanes.firstOrNull { it.trackId == item.trackId }?.kind ?: return
    val targets = start.laneSnapTargets(item.id)
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    interaction.itemLift = ItemLift(item, item.startUs, item.trackId)
    var snapped = false
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: return
            if (!change.pressed) break
            change.consume()
            val now = frame()
            val wantedUs = (item.startUs + now.scale.toUs(change.position.x - down.position.x)).coerceAtLeast(0)
            val startUs = snap(wantedUs, item.durationUs, targets, now.snapUs)
            val isSnapped = startUs != wantedUs
            if (isSnapped && !snapped) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            snapped = isSnapped
            val trackId = now.laneOfKindNear(kind, change.position.y)?.trackId ?: item.trackId
            interaction.itemLift = ItemLift(item, startUs, trackId)
        }
        val lift = interaction.itemLift ?: return
        if (lift.startUs != item.startUs || lift.trackId != item.trackId) actions().onMoveItem(item.id, lift.startUs, lift.trackId)
    } finally {
        interaction.itemLift = null
    }
}

/** A long-pressed main clip follows the finger; dropping it past other clips' middles reorders. */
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
