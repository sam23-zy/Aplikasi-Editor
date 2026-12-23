package com.frameflow.studio.feature.editor.timeline

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.thumbnail.VideoFrameRequest
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.trimmedBy
import com.frameflow.studio.core.ui.MediaThumbnail
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.LaneItemUi
import com.frameflow.studio.feature.editor.LaneUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.isSound
import com.frameflow.studio.feature.editor.speedLabel
import com.frameflow.studio.feature.editor.transitions.transitionName
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How a lane that is muted or hidden is drawn. */
private const val OFF_ALPHA = 0.5f

/** How what lies past the project's end is drawn: it is neither played nor exported. */
private const val PAST_END_ALPHA = 0.4f

/** How much of the frames under a transition marker its disc hides. */
private const val MARKER_DISC_ALPHA = 0.85f

/**
 * Every lane, scrolled up by the frame's scroll, then a veil over what lies past the project's
 * end, then the lanes' gutters at the left edge.
 */
@Composable
internal fun Lanes(
    frame: TimelineFrame,
    interaction: TimelineInteraction,
    onSelect: (String?) -> Unit,
    onSetTrackOff: (String, Boolean) -> Unit,
    onOpenTransition: (String) -> Unit,
    onScrollTo: (Float) -> Unit,
    modifier: Modifier,
) {
    val layout = frame.lanes
    Layout(
        // TalkBack scrolls the lanes as it would a list.
        modifier = modifier.semantics {
            verticalScrollAxisRange = ScrollAxisRange(value = { frame.scrollPx }, maxValue = { layout.maxScrollPx })
            scrollBy { _, y ->
                onScrollTo(frame.scrollPx + y)
                true
            }
        },
        measurePolicy = PlaceAtRects,
        content = {
            layout.lanes.forEachIndexed { index, lane ->
                key(lane.trackId) {
                    val rect = PxRect(0f, layout.topsPx[index] - frame.scrollPx, frame.metrics.widthPx, layout.heightsPx[index])
                    val laneModifier = Modifier.layoutId(rect).testTag("lane_${lane.trackId}")
                    if (lane.kind == TrackKind.MAIN) {
                        MainLane(lane, frame, interaction, onSelect, onOpenTransition, laneModifier)
                    } else {
                        ItemLane(lane, frame, interaction, heightPx = rect.height, onSelect, laneModifier)
                    }
                }
            }
            PastTheEnd(frame)
            layout.lanes.forEachIndexed { index, lane ->
                if (lane.hasGutter) {
                    key("gutter", lane.trackId) {
                        Gutter(
                            lane = lane,
                            onToggle = { onSetTrackOff(lane.trackId, !lane.off) },
                            modifier = Modifier.layoutId(
                                PxRect(0f, layout.topsPx[index] - frame.scrollPx, layout.gutterPx, layout.heightsPx[index]),
                            ),
                        )
                    }
                }
            }
        },
    )
}

/** A main clip as it is drawn: live trims applied, at its drawn start. */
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

/**
 * A main clip on screen: [clipLeft] is where the clip starts, [left] and [right] the edges it is
 * drawn between (they differ from the clip's own in a transition), [boxLeft]..[boxRight] the part
 * that is composed.
 */
private class PlacedClip(
    val shown: ShownClip,
    val number: Int,
    val clipLeft: Float,
    val left: Float,
    val right: Float,
    val boxLeft: Float,
    val boxRight: Float,
)

/** Position and size of a child, in pixels of its parent. */
internal data class PxRect(val x: Float, val y: Float, val width: Float, val height: Float)

/** Places every child at the [PxRect] it carries as its layout id. */
internal val PlaceAtRects = MeasurePolicy { measurables: List<Measurable>, constraints: Constraints ->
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

/**
 * The main lane: the clips' frames, the selected clip's trim handles, the markers of the
 * boundaries that can hold a transition and, while a clip is lifted, where it would land.
 */
@Composable
private fun MainLane(
    lane: LaneUi,
    frame: TimelineFrame,
    interaction: TimelineInteraction,
    onSelect: (String?) -> Unit,
    onOpenTransition: (String) -> Unit,
    modifier: Modifier,
) {
    val metrics = frame.metrics
    val trim = interaction.trim
    val lift = interaction.lift
    val shown = remember(frame.clips, trim) { shownClips(frame.clips, trim) }
    val shownClips = remember(shown) { shown.map { it.clip.copy(startUs = it.startUs) } }
    val spans = remember(shownClips) { mainClipSpans(shownClips) }
    val windowStart = -metrics.marginPx
    val windowEnd = metrics.widthPx + metrics.marginPx
    // A lifted clip leaves its boundaries; they come back where it is dropped.
    val markers = if (lift != null) {
        emptyList()
    } else {
        boundaryMarkers(shownClips, spans, frame.selectedClipId, frame::xOf, metrics.markerPx, metrics.markerReachPx)
            .filter { it.x + metrics.markerPx >= windowStart && it.x - metrics.markerPx <= windowEnd }
    }
    val placed = shown.mapIndexedNotNull { index, clip ->
        val offsetPx = if (lift?.clipId == clip.ui.id) lift.offsetPx else 0f
        val left = frame.xOf(spans[index].first) + offsetPx
        val right = frame.xOf(spans[index].last + 1) + offsetPx
        if (right < windowStart || left > windowEnd) {
            null
        } else {
            PlacedClip(clip, number = index + 1, frame.xOf(clip.startUs) + offsetPx, left, right, max(left, windowStart), min(right, windowEnd))
        }
    }
    // The lifted clip is drawn last, over the others.
    val ordered = if (lift == null) placed else placed.sortedBy { it.shown.ui.id == lift.clipId }
    val withHandles = placed.firstOrNull { it.shown.ui.id == frame.selectedClipId && !it.shown.ui.offline }?.takeIf { lift == null }
    val height = metrics.mainHeightPx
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
                        laneMuted = lane.off,
                        onTap = { onSelect(id.takeUnless { it == frame.selectedClipId }) },
                        modifier = Modifier.layoutId(PxRect(clip.boxLeft, 0f, clip.boxRight - clip.boxLeft, height)),
                    )
                }
            }
            if (withHandles != null) {
                val id = withHandles.shown.ui.id
                val width = metrics.handleWidthPx
                if (withHandles.left - width <= windowEnd && withHandles.left >= windowStart) {
                    TrimHandle(TrimEdge.START, id, Modifier.layoutId(PxRect(withHandles.left - width, 0f, width, height)))
                }
                if (withHandles.right <= windowEnd && withHandles.right + width >= windowStart) {
                    TrimHandle(TrimEdge.END, id, Modifier.layoutId(PxRect(withHandles.right, 0f, width, height)))
                }
            }
            for (marker in markers) {
                key("boundary", marker.clipId) {
                    val size = metrics.markerPx
                    TransitionMarker(
                        transition = marker.transition,
                        open = marker.clipId == frame.openTransitionId,
                        onOpen = { onOpenTransition(marker.clipId) },
                        modifier = Modifier
                            .layoutId(PxRect(marker.x - size / 2, (height - size) / 2, size, size))
                            .testTag("boundary_${marker.clipId}"),
                    )
                }
            }
            if (lift != null) {
                dropMarkerX(frame, lift)?.let { x ->
                    val width = with(LocalDensity.current) { 3.dp.toPx() }
                    Box(
                        Modifier
                            .layoutId(PxRect(x - width / 2, -width, width, height + 2 * width))
                            .clip(RoundedCornerShape(2.dp))
                            .background(FrameflowTheme.colors.accent),
                    )
                }
            }
        },
    )
}

/**
 * The marker of a boundary between main clips: ◇ for a cut, ◆ for a transition, in the accent
 * while its transition is open. Taps reach it through the timeline's gestures; TalkBack clicks it.
 */
@Composable
private fun TransitionMarker(transition: Transition?, open: Boolean, onOpen: () -> Unit, modifier: Modifier) {
    val colors = FrameflowTheme.colors
    val description = stringResource(R.string.editor_transition_marker, stringResource(transitionName(transition?.kind)))
    val tint = if (open) colors.accent else colors.textPrimary
    Canvas(
        modifier.semantics {
            contentDescription = description
            role = Role.Button
            selected = open
            onClick {
                onOpen()
                true
            }
        },
    ) {
        // A disc in the canvas colour keeps the diamond clear of the frames under it.
        drawCircle(colors.canvas.copy(alpha = MARKER_DISC_ALPHA))
        if (open) drawCircle(tint, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        val half = size.minDimension * 0.26f
        val diamond = Path().apply {
            moveTo(center.x, center.y - half)
            lineTo(center.x + half, center.y)
            lineTo(center.x, center.y + half)
            lineTo(center.x - half, center.y)
            close()
        }
        if (transition != null) {
            drawPath(diamond, tint)
        } else {
            drawPath(diamond, tint, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }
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
    laneMuted: Boolean,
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
            Filmstrip(ui, clip, frame, fromPx = placed.boxLeft - placed.clipLeft, widthPx = boxWidthPx, Modifier.matchParentSize())
        }
        if (shownToPx - shownFromPx >= with(LocalDensity.current) { 40.dp.toPx() }) {
            // The clip's description already says this; the label is for the eye only.
            ClipLabel(
                duration = duration,
                speed = clip.speed,
                // A muted main lane still plays its pictures, so its clips are marked rather than dimmed.
                muted = ui.hasSound && (clip.volume == 0f || laneMuted),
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

/** The frames of the part of [clip] that is composed, from [fromPx] (from the clip's start) for [widthPx]. */
@Composable
private fun Filmstrip(ui: ClipUi, clip: Clip, frame: TimelineFrame, fromPx: Float, widthPx: Float, modifier: Modifier) {
    val metrics = frame.metrics
    val tiles = filmstripTiles(clip, frame.scale, metrics.tileWidthPx, fromPx, fromPx + widthPx)
    val tileWidth = metrics.tileWidthPx.roundToInt()
    val tileHeight = metrics.mainHeightPx.roundToInt()
    Layout(
        modifier = modifier,
        measurePolicy = PlaceAtRects,
        content = {
            tiles.forEach { tile ->
                key(tile.index) {
                    val tileModifier = Modifier
                        .layoutId(PxRect(tile.startPx - fromPx, 0f, tile.widthPx, metrics.mainHeightPx))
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

/**
 * A lane of sound, titles, captions or overlays: the items in view, drawn at half strength when the
 * lane is off. A running trim shows on its item, the selected item carries its trim handles, and a
 * lifted item is drawn over the lane it would land on rather than its own.
 */
@Composable
private fun ItemLane(
    lane: LaneUi,
    frame: TimelineFrame,
    interaction: TimelineInteraction,
    heightPx: Float,
    onSelect: (String?) -> Unit,
    modifier: Modifier,
) {
    val metrics = frame.metrics
    val windowStart = -metrics.marginPx
    val windowEnd = metrics.widthPx + metrics.marginPx
    val trim = interaction.itemTrim
    val lift = interaction.itemLift
    val inView = lane.items.indicesBetween(frame.timeAt(windowStart), frame.timeAt(windowEnd))
    val shown = buildList {
        for (index in inView) {
            val item = lane.items[index]
            if (item.id == lift?.item?.id) continue
            add(if (item.id == trim?.clipId) item.trimmedBy(trim) else item)
        }
        // A trim can bring an item from out of view into it.
        if (trim != null && none { it.id == trim.clipId }) {
            lane.items.firstOrNull { it.id == trim.clipId }?.let { add(it.trimmedBy(trim)) }
        }
        if (lift != null && lift.trackId == lane.trackId) add(lift.item.copy(trackId = lane.trackId, startUs = lift.startUs))
    }
    val withHandles = shown.firstOrNull { it.id == frame.selectedClipId && !it.offline }?.takeIf { lift == null }
    Layout(
        modifier = modifier.then(if (lane.off) Modifier.alpha(OFF_ALPHA) else Modifier),
        measurePolicy = PlaceAtRects,
        content = {
            for (item in shown) {
                key(item.id) {
                    val left = frame.xOf(item.startUs)
                    val boxLeft = max(left, windowStart)
                    val boxRight = min(frame.xOf(item.endUs), windowEnd)
                    LaneItem(
                        item = item,
                        kind = lane.kind,
                        frame = frame,
                        fromPx = boxLeft - left,
                        shownFromPx = (0f - boxLeft).coerceIn(0f, (boxRight - boxLeft).coerceAtLeast(0f)),
                        selected = item.id == frame.selectedClipId,
                        lifted = item.id == lift?.item?.id,
                        onTap = { onSelect(item.id.takeUnless { it == frame.selectedClipId }) },
                        modifier = Modifier.layoutId(PxRect(boxLeft, 0f, (boxRight - boxLeft).coerceAtLeast(0f), heightPx)),
                    )
                }
            }
            if (withHandles != null) {
                val width = metrics.handleWidthPx
                val left = frame.xOf(withHandles.startUs)
                val right = frame.xOf(withHandles.endUs)
                if (left - width <= windowEnd && left >= windowStart) {
                    TrimHandle(TrimEdge.START, withHandles.id, Modifier.layoutId(PxRect(left - width, 0f, width, heightPx)))
                }
                if (right <= windowEnd && right + width >= windowStart) {
                    TrimHandle(TrimEdge.END, withHandles.id, Modifier.layoutId(PxRect(right, 0f, width, heightPx)))
                }
            }
        },
    )
}

/** This item as a running [trim] leaves it: a sound's waveform starts where its new source start is. */
private fun LaneItemUi.trimmedBy(trim: TrimDrag): LaneItemUi {
    val startUs = if (trim.edge == TrimEdge.START) startUs + trim.deltaUs else startUs
    val endUs = if (trim.edge == TrimEdge.END) endUs + trim.deltaUs else endUs
    val asset = asset
    val clip = if (clip != null && asset != null) clip.trimmedBy(trim.edge, trim.deltaUs, asset) else clip
    return copy(startUs = startUs, durationUs = endUs - startUs, clip = clip)
}

/**
 * One item on a lane. Sound shows its waveform (a flat line while it is read) under its name;
 * titles and captions show their words. [fromPx] is how far into the item the box starts, and
 * [shownFromPx] where in the box the screen begins, so the name stays in view.
 */
@Composable
private fun LaneItem(
    item: LaneItemUi,
    kind: TrackKind,
    frame: TimelineFrame,
    fromPx: Float,
    shownFromPx: Float,
    selected: Boolean,
    lifted: Boolean,
    onTap: () -> Unit,
    modifier: Modifier,
) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    val description = itemDescription(item, kind, frame.durationUs)
    val words = kind == TrackKind.TEXT || kind == TrackKind.CAPTIONS
    Box(
        modifier
            .testTag("item_${item.id}")
            .semantics {
                contentDescription = description
                this.selected = selected
                onClick { onTap(); true }
            }
            .then(if (lifted) Modifier.shadow(8.dp, shape).alpha(0.92f) else Modifier)
            .clip(shape)
            .background(if (words) colors.surface3 else colors.surface2),
    ) {
        val clip = item.clip
        if (kind == TrackKind.AUDIO && clip != null && !item.offline) {
            WaveformStrip(
                waveform = item.asset?.let { frame.waveforms[it.id] },
                clip = clip,
                scale = frame.scale,
                fromPx = fromPx,
                color = colors.textTertiary,
                modifier = Modifier
                    .matchParentSize()
                    .padding(top = 15.dp, bottom = 3.dp),
            )
        }
        ItemLabel(
            item = item,
            icon = kind.itemIcon,
            modifier = Modifier
                .align(if (kind == TrackKind.AUDIO) Alignment.TopStart else Alignment.CenterStart)
                .offset { IntOffset(shownFromPx.roundToInt(), 0) }
                .clearAndSetSemantics { },
        )
        if (selected) Box(Modifier.matchParentSize().border(2.dp, colors.accent, shape))
    }
}

/** The kind of item, its name or words, and the offline mark: for the eye only, as the item's description says it all. */
@Composable
private fun ItemLabel(item: LaneItemUi, icon: FfIcon, modifier: Modifier) {
    val colors = FrameflowTheme.colors
    Row(
        modifier = modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FfIconImage(
            if (item.offline) FfIcons.Warning else icon,
            contentDescription = null,
            modifier = Modifier.padding(end = 4.dp).size(12.dp),
            tint = colors.textSecondary,
        )
        Text(
            text = item.label,
            style = FrameflowTheme.typography.caption,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** What TalkBack reads for an item: "Audio, Song, 0:05 to 0:25", and whether it is offline or past the end. */
@Composable
private fun itemDescription(item: LaneItemUi, kind: TrackKind, projectEndUs: Long): String {
    var text = stringResource(
        R.string.editor_item_description,
        stringResource(kind.itemName),
        item.label,
        TimeFormat.duration(item.startUs),
        TimeFormat.duration(item.endUs),
    )
    if (item.offline) text = stringResource(R.string.editor_item_offline, text)
    if (item.endUs > projectEndUs) text = stringResource(R.string.editor_item_past_end, text)
    return text
}

@get:StringRes
private val TrackKind.itemName: Int
    get() = when (this) {
        TrackKind.MAIN, TrackKind.OVERLAY -> R.string.editor_item_overlay
        TrackKind.AUDIO -> R.string.editor_item_audio
        TrackKind.TEXT -> R.string.editor_item_text
        TrackKind.CAPTIONS -> R.string.editor_item_caption
    }

private val TrackKind.itemIcon: FfIcon
    get() = when (this) {
        TrackKind.MAIN, TrackKind.OVERLAY -> FfIcons.Layers
        TrackKind.AUDIO -> FfIcons.Music
        TrackKind.TEXT -> FfIcons.Text
        TrackKind.CAPTIONS -> FfIcons.Captions
    }

@get:StringRes
private val TrackKind.laneName: Int
    get() = when (this) {
        TrackKind.MAIN -> R.string.editor_lane_main
        TrackKind.OVERLAY -> R.string.editor_lane_overlay
        TrackKind.AUDIO -> R.string.editor_lane_audio
        TrackKind.TEXT -> R.string.editor_lane_text
        TrackKind.CAPTIONS -> R.string.editor_lane_captions
    }

/** The strip at a lane's left edge that mutes a lane of sound, or hides any other. */
@Composable
private fun Gutter(lane: LaneUi, onToggle: () -> Unit, modifier: Modifier) {
    val colors = FrameflowTheme.colors
    val sound = lane.kind.isSound()
    val name = stringResource(lane.kind.laneName)
    val state = stringResource(if (sound) R.string.editor_lane_muted else R.string.editor_lane_hidden)
    val action = stringResource(
        when {
            sound && lane.off -> R.string.editor_lane_unmute
            sound -> R.string.editor_lane_mute
            lane.off -> R.string.editor_lane_show
            else -> R.string.editor_lane_hide
        },
    )
    val icon = when {
        sound && lane.off -> FfIcons.VolumeOff
        sound -> FfIcons.VolumeOn
        lane.off -> FfIcons.Hidden
        else -> FfIcons.Visible
    }
    Box(
        modifier
            .testTag("gutter_${lane.trackId}")
            .background(colors.canvas)
            .semantics {
                contentDescription = name
                role = Role.Button
                if (lane.off) stateDescription = state
                onClick(label = action) { onToggle(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (lane.off) colors.textTertiary else colors.textSecondary)
    }
}

/** A veil of the canvas over everything after the project's end, so items there show at 40%. */
@Composable
private fun PastTheEnd(frame: TimelineFrame) {
    val x = frame.xOf(frame.durationUs).coerceAtLeast(0f)
    val width = frame.metrics.widthPx - x
    if (width <= 0f) return
    Box(
        Modifier
            .layoutId(PxRect(x, 0f, width, frame.lanes.viewportPx))
            .background(FrameflowTheme.colors.canvas.copy(alpha = 1f - PAST_END_ALPHA)),
    )
}
