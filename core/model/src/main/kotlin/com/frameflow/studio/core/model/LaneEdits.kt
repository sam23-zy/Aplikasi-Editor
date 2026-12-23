package com.frameflow.studio.core.model

/*
 * Edits of the lanes beside the main track: sound, titles, captions and, later, overlays. Items on
 * a lane are sorted by start and never overlap, and a lane left empty is removed. Each edit returns
 * this same document when it does not apply or would change nothing, so callers can tell with ===.
 */

/** How tracks are stored: the main track, overlays and texts from the bottom layer up, captions, sound. */
private val STORAGE_ORDER = listOf(TrackKind.MAIN, TrackKind.OVERLAY, TrackKind.TEXT, TrackKind.CAPTIONS, TrackKind.AUDIO)

/**
 * The tracks as the timeline draws them, top to bottom: captions, texts and overlays with the top
 * layer first, the main track, then sound in the order it was added.
 */
fun Timeline.lanesInScreenOrder(): List<Track> {
    fun of(kind: TrackKind) = tracks.filter { it.kind == kind }
    return of(TrackKind.CAPTIONS) + of(TrackKind.TEXT).asReversed() + of(TrackKind.OVERLAY).asReversed() +
        of(TrackKind.MAIN) + of(TrackKind.AUDIO)
}

/** [track] added in storage order: a new overlay or text track becomes the top layer of its kind; new sound goes last. */
fun Timeline.withNewTrack(track: Track): Timeline {
    val rank = STORAGE_ORDER.indexOf(track.kind)
    val index = tracks.indexOfLast { STORAGE_ORDER.indexOf(it.kind) <= rank } + 1
    return copy(tracks = tracks.toMutableList().apply { add(index, track) })
}

/** Whether an item from [startUs] lasting [durationUs] fits on this lane beside every item but [ignoringId]. */
fun Track.fits(startUs: Long, durationUs: Long, ignoringId: String? = null): Boolean {
    if (startUs < 0) return false
    val endUs = startUs + durationUs
    return spans().none { it.id != ignoringId && it.startUs < endUs && startUs < it.endUs }
}

/** How far an item's edges may be trimmed on the timeline. */
data class TrimRange(val earliestStartUs: Long, val latestEndUs: Long)

/**
 * The trim limits of [itemId]: its lane neighbours and zero, then what its source holds (a photo
 * or a text lasts at most [MAX_ITEM_US]). Main clips are packed, so only their source limits count.
 */
fun ProjectDocument.trimRange(itemId: String): TrimRange? {
    val track = timeline.trackOf(itemId) ?: return null
    val item = track.spans().first { it.id == itemId }
    val clip = track.clips.firstOrNull { it.id == itemId }
    val own = ownTrimRange(item, clip, clip?.let { asset(it.assetId) })
    if (track.kind == TrackKind.MAIN) return own
    val others = track.spans().filter { it.id != itemId }
    val beforeUs = others.filter { it.endUs <= item.startUs }.maxOfOrNull { it.endUs } ?: 0L
    val afterUs = others.filter { it.startUs >= item.endUs }.minOfOrNull { it.startUs }
    return own.within(beforeUs, afterUs)
}

/**
 * [trimRange] of every item on [track], by id, worked out together: a caption track of thousands
 * of cues takes two sorts rather than a search of the track for each cue.
 */
fun ProjectDocument.trimRanges(track: Track): Map<String, TrimRange> {
    val spans = track.spans()
    val ends = LongArray(spans.size) { spans[it].endUs }.apply { sort() }
    val starts = LongArray(spans.size) { spans[it].startUs }.apply { sort() }
    val media = assets.associateBy { it.id }
    val ranges = LinkedHashMap<String, TrimRange>(spans.size * 2)
    val clips = track.clips.associateBy { it.id }
    for (item in spans) {
        val clip = clips[item.id]
        val own = ownTrimRange(item, clip, clip?.let { media[it.assetId] })
        ranges[item.id] = if (track.kind == TrackKind.MAIN) {
            own
        } else {
            // An item's own end is never at or before its start, nor its start at or after its end.
            val before = ends.lastAtMost(item.startUs) ?: 0L
            own.within(before, starts.firstAtLeast(item.endUs))
        }
    }
    return ranges
}

/** How far [item] could reach by its source alone: a photo or a text lasts at most [MAX_ITEM_US]. */
private fun ownTrimRange(item: Span, clip: Clip?, asset: MediaAsset?): TrimRange {
    if (clip == null || asset == null || asset.kind == MediaKind.IMAGE) {
        return TrimRange(item.endUs - MAX_ITEM_US, item.startUs + MAX_ITEM_US)
    }
    val speed = clip.speed.toDouble()
    val mediaEndUs = if (asset.durationUs > 0) asset.durationUs else clip.sourceEndUs
    return TrimRange(clip.startUs - (clip.sourceStartUs / speed).toLong(), clip.endUs + ((mediaEndUs - clip.sourceEndUs) / speed).toLong())
}

/** This range kept after the lane's item ending at [beforeUs] and before the one starting at [afterUs], and after zero. */
private fun TrimRange.within(beforeUs: Long, afterUs: Long?): TrimRange =
    TrimRange(maxOf(earliestStartUs, beforeUs, 0L), afterUs?.let { minOf(it, latestEndUs) } ?: latestEndUs)

/** The largest value at most [limit] in this sorted array, or null. */
private fun LongArray.lastAtMost(limit: Long): Long? {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid] <= limit) low = mid + 1 else high = mid
    }
    return if (low == 0) null else this[low - 1]
}

/** The smallest value at least [limit] in this sorted array, or null. */
private fun LongArray.firstAtLeast(limit: Long): Long? {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid] < limit) low = mid + 1 else high = mid
    }
    return if (low == size) null else this[low]
}

/**
 * Puts [clip] at its own start on the first [kind] lane, top first, where it fits, else on a new
 * lane while the kind has room. Only OVERLAY and AUDIO lanes hold clips.
 */
fun ProjectDocument.placeClip(kind: TrackKind, clip: Clip, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    if (kind != TrackKind.OVERLAY && kind != TrackKind.AUDIO) return this
    return place(kind, clip.id, clip.startUs, clip.durationUs, newTrackId, nowMillis) { it.copy(clips = it.clips + clip) }
}

/** As [placeClip], for a title on a TEXT lane or a cue on the CAPTIONS track. */
fun ProjectDocument.placeText(kind: TrackKind, text: TextClip, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    if (kind != TrackKind.TEXT && kind != TrackKind.CAPTIONS) return this
    return place(kind, text.id, text.startUs, text.durationUs, newTrackId, nowMillis) { it.copy(texts = it.texts + text) }
}

/**
 * Moves a lane item to [toStartUs] (at least zero): onto [toTrackId] if that lane is of its kind and
 * has room, else its own lane, else another lane of its kind, top first, else a new lane.
 */
fun ProjectDocument.moveItem(
    itemId: String,
    toStartUs: Long,
    toTrackId: String?,
    newTrackId: () -> String,
    nowMillis: Long,
): ProjectDocument {
    val from = timeline.trackOf(itemId) ?: return this
    if (from.kind == TrackKind.MAIN) return this
    val item = from.spans().first { it.id == itemId }
    val startUs = toStartUs.coerceAtLeast(0)
    val lanes = timeline.lanesInScreenOrder().filter { it.kind == from.kind }
    val target = (listOfNotNull(lanes.firstOrNull { it.id == toTrackId }, from) + lanes)
        .firstOrNull { it.fits(startUs, item.durationUs, ignoringId = itemId) }
    if (target?.id == from.id && startUs == item.startUs) return this
    val lifted = timeline.replaced(from.id) { it.without(itemId) }
    val dropped: (Track) -> Track = { lane -> lane.withItemOf(from, itemId, startUs) }
    val moved = when {
        target != null -> lifted.replaced(target.id, dropped)
        timeline.tracks.count { it.kind == from.kind } < from.kind.maxTracks -> {
            val laneId = newTrackId().takeUnless { id -> timeline.tracks.any { it.id == id } } ?: return this
            lifted.withNewTrack(dropped(emptyLane(from.kind, laneId)))
        }
        else -> return this
    }
    return withLanes(moved, nowMillis)
}

/**
 * Moves an edge of [itemId] by [deltaUs] of timeline. Main clips trim as before; a lane item stays
 * within [trimRange] and keeps at least [MIN_CLIP_US], and its other edge stays where it is.
 */
fun ProjectDocument.trimItem(itemId: String, edge: TrimEdge, deltaUs: Long, nowMillis: Long): ProjectDocument {
    val track = timeline.trackOf(itemId) ?: return this
    if (track.kind == TrackKind.MAIN) return trimClip(itemId, edge, deltaUs, nowMillis)
    val range = trimRange(itemId) ?: return this
    val clip = track.clips.firstOrNull { it.id == itemId }
    val edited = if (clip != null) {
        val asset = asset(clip.assetId) ?: return this
        val trimmed = when (edge) {
            TrimEdge.START -> {
                val startUs = (clip.startUs + deltaUs).clampedTo(range.earliestStartUs, clip.endUs - MIN_CLIP_US)
                clip.trimmedBy(TrimEdge.START, startUs - clip.startUs, asset).let { it.copy(startUs = clip.endUs - it.durationUs) }
            }
            TrimEdge.END -> {
                val endUs = (clip.endUs + deltaUs).clampedTo(clip.startUs + MIN_CLIP_US, range.latestEndUs)
                clip.trimmedBy(TrimEdge.END, endUs - clip.endUs, asset)
            }
        }
        track.copy(clips = track.clips.map { if (it.id == itemId) trimmed else it })
    } else {
        val text = track.texts.first { it.id == itemId }
        val trimmed = when (edge) {
            TrimEdge.START -> {
                val startUs = (text.startUs + deltaUs).clampedTo(range.earliestStartUs, text.endUs - MIN_CLIP_US)
                // A title's keyframes count from its start, so they move back as the start moves on.
                text.copy(startUs = startUs, durationUs = text.endUs - startUs, keyframes = text.keyframes.startMovedBy(startUs - text.startUs, text.placement))
            }
            TrimEdge.END -> {
                val endUs = (text.endUs + deltaUs).clampedTo(text.startUs + MIN_CLIP_US, range.latestEndUs)
                text.copy(durationUs = endUs - text.startUs)
            }
        }
        track.copy(texts = track.texts.map { if (it.id == itemId) trimmed else it })
    }
    return withLanes(timeline.replaced(track.id) { edited }, nowMillis)
}

/** Whether [splitItem] can cut [itemId] at [atUs], leaving at least [MIN_CLIP_US] on each side. */
fun ProjectDocument.canSplitItem(itemId: String, atUs: Long): Boolean {
    val track = timeline.trackOf(itemId) ?: return false
    val text = track.texts.firstOrNull { it.id == itemId } ?: return canSplit(itemId, atUs)
    return atUs - text.startUs >= MIN_CLIP_US && text.endUs - atUs >= MIN_CLIP_US
}

/**
 * Cuts [itemId] at [atUs]; the second part gets [newId]. A text's two parts say the same: the first
 * keeps the way in, the second the way out.
 */
fun ProjectDocument.splitItem(itemId: String, atUs: Long, newId: String, nowMillis: Long): ProjectDocument {
    if (!canSplitItem(itemId, atUs) || hasItem(newId)) return this
    val track = checkNotNull(timeline.trackOf(itemId))
    val text = track.texts.firstOrNull { it.id == itemId } ?: return splitClip(itemId, atUs, newId, nowMillis)
    val offsetUs = atUs - text.startUs
    val (firstKeys, secondKeys) = text.keyframes.splitAt(offsetUs, text.placement, -offsetUs)
    val first = text.copy(durationUs = offsetUs, animation = text.animation.copy(exit = TextExit.NONE), keyframes = firstKeys)
    val second = text.copy(
        id = newId,
        startUs = atUs,
        durationUs = text.endUs - atUs,
        animation = text.animation.copy(enter = TextEnter.NONE),
        keyframes = secondKeys,
    )
    val edited = track.copy(texts = track.texts.flatMap { if (it.id == itemId) listOf(first, second) else listOf(it) })
    return withLanes(timeline.replaced(track.id) { edited }, nowMillis)
}

/**
 * A copy of [itemId] with [newId]: main clips as before; a lane item right after the original on
 * its lane, or else at the same time on another lane.
 */
fun ProjectDocument.duplicateItem(itemId: String, newId: String, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    val track = timeline.trackOf(itemId) ?: return this
    if (hasItem(newId)) return this
    if (track.kind == TrackKind.MAIN) return duplicateClip(itemId, newId, nowMillis)
    val clip = track.clips.firstOrNull { it.id == itemId }
    if (clip != null) {
        val after = clip.copy(id = newId, startUs = clip.endUs)
        return if (track.fits(after.startUs, after.durationUs)) {
            withLanes(timeline.replaced(track.id) { it.copy(clips = it.clips + after) }, nowMillis)
        } else {
            placeClip(track.kind, clip.copy(id = newId), newTrackId, nowMillis)
        }
    }
    val text = track.texts.first { it.id == itemId }
    val after = text.copy(id = newId, startUs = text.endUs)
    return if (track.fits(after.startUs, after.durationUs)) {
        withLanes(timeline.replaced(track.id) { it.copy(texts = it.texts + after) }, nowMillis)
    } else {
        placeText(track.kind, text.copy(id = newId), newTrackId, nowMillis)
    }
}

/** Removes a clip or text from whichever track holds it; a lane left empty goes, and so does the selection of it. */
fun ProjectDocument.removeItem(itemId: String, nowMillis: Long): ProjectDocument {
    val track = timeline.trackOf(itemId) ?: return this
    val remaining = track.without(itemId).let { if (it.kind == TrackKind.MAIN) it.packed() else it }
    val selection = editorState.selectedClipId.takeUnless { it == itemId }
    return copy(
        timeline = timeline.replaced(track.id) { remaining }.tidied(),
        editorState = editorState.copy(selectedClipId = selection),
        updatedAtMillis = nowMillis,
    )
}

/** Silences a MAIN or AUDIO track, or hides any other, when [off]. */
fun ProjectDocument.setTrackOff(trackId: String, off: Boolean, nowMillis: Long): ProjectDocument {
    val track = timeline.tracks.firstOrNull { it.id == trackId } ?: return this
    val changed = when (track.kind) {
        TrackKind.MAIN, TrackKind.AUDIO -> track.copy(muted = off)
        else -> track.copy(hidden = off)
    }
    if (changed == track) return this
    return copy(timeline = timeline.replaced(trackId) { changed }, updatedAtMillis = nowMillis)
}

/** One item's place on its lane. */
internal data class Span(val id: String, val startUs: Long, val endUs: Long) {
    val durationUs: Long get() = endUs - startUs
}

internal fun Track.spans(): List<Span> =
    clips.map { Span(it.id, it.startUs, it.endUs) } + texts.map { Span(it.id, it.startUs, it.endUs) }

/** The start of the first item after [itemId] on this lane, if any. */
internal fun Track.nextStartAfter(itemId: String): Long? {
    val item = spans().firstOrNull { it.id == itemId } ?: return null
    return spans().filter { it.id != itemId && it.startUs >= item.startUs }.minOfOrNull { it.startUs }
}

internal fun ProjectDocument.hasItem(itemId: String): Boolean = timeline.trackOf(itemId) != null

/** At most [max] characters of this, counted as code points, never cutting one in half. */
internal fun String.cutToCodePoints(max: Int): String =
    if (codePointCount(0, length) <= max) this else substring(0, offsetByCodePoints(0, max))

/** [lanes] tidied, as this document's timeline: the same document when nothing changed. */
internal fun ProjectDocument.withLanes(lanes: Timeline, nowMillis: Long): ProjectDocument {
    val tidy = lanes.tidied()
    return if (tidy == timeline) this else copy(timeline = tidy, updatedAtMillis = nowMillis)
}

/** Every lane's items sorted with their fades fitted; lanes other than the main track that hold nothing are left out. */
private fun Timeline.tidied(): Timeline = Timeline(
    tracks.mapNotNull { track ->
        when {
            track.kind == TrackKind.MAIN -> track
            track.clips.isEmpty() && track.texts.isEmpty() -> null
            else -> track.copy(
                clips = track.clips.sortedBy { it.startUs }.map { it.withFadesFitted() },
                texts = track.texts.sortedBy { it.startUs },
            )
        }
    },
)

internal fun Timeline.replaced(trackId: String, change: (Track) -> Track): Timeline =
    copy(tracks = tracks.map { if (it.id == trackId) change(it) else it })

private fun ProjectDocument.place(
    kind: TrackKind,
    itemId: String,
    startUs: Long,
    durationUs: Long,
    newTrackId: () -> String,
    nowMillis: Long,
    add: (Track) -> Track,
): ProjectDocument {
    if (startUs < 0 || durationUs <= 0 || hasItem(itemId)) return this
    val lane = timeline.lanesInScreenOrder().firstOrNull { it.kind == kind && it.fits(startUs, durationUs) }
    val placed = when {
        lane != null -> timeline.replaced(lane.id, add)
        timeline.tracks.count { it.kind == kind } < kind.maxTracks -> {
            val laneId = newTrackId().takeUnless { id -> timeline.tracks.any { it.id == id } } ?: return this
            timeline.withNewTrack(add(emptyLane(kind, laneId)))
        }
        else -> return this
    }
    return withLanes(placed, nowMillis)
}

private fun emptyLane(kind: TrackKind, id: String) =
    Track(id = id, kind = kind, captionStyle = if (kind == TrackKind.CAPTIONS) CaptionStyle() else null)

private fun Track.without(itemId: String) =
    copy(clips = clips.filterNot { it.id == itemId }, texts = texts.filterNot { it.id == itemId })

/** This lane with [itemId] from [source] added at [startUs]. */
private fun Track.withItemOf(source: Track, itemId: String, startUs: Long): Track {
    val clip = source.clips.firstOrNull { it.id == itemId }
    return if (clip != null) {
        copy(clips = clips + clip.copy(startUs = startUs))
    } else {
        copy(texts = texts + source.texts.first { it.id == itemId }.copy(startUs = startUs))
    }
}
