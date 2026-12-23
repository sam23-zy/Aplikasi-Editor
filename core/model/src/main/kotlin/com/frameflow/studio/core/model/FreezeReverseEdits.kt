package com.frameflow.studio.core.model

/** How long a frozen frame lasts. */
const val FREEZE_US = 3_000_000L

/** The most trimmed source Reverse renders. */
const val MAX_REVERSE_US = 60_000_000L

/** A main-track video clip, with [atUs] inside its own part (outside any transition overlap). */
fun ProjectDocument.canFreeze(clipId: String, atUs: Long): Boolean {
    val main = timeline.mainTrack ?: return false
    val index = main.clips.indexOfFirst { it.id == clipId }
    if (index < 0 || asset(main.clips[index].assetId)?.kind != MediaKind.VIDEO) return false
    return atUs in main.ownPart(index)
}

/** The source position of the frame [clipId] shows at [atUs]: [Clip.contentUsAt] for video. */
fun ProjectDocument.freezeSourceUs(clipId: String, atUs: Long): Long? {
    val clip = timeline.mainTrack?.clips?.firstOrNull { it.id == clipId } ?: return null
    if (asset(clip.assetId)?.kind != MediaKind.VIDEO) return null
    val timeUs = atUs.coerceIn(clip.startUs, clip.endUs)
    return clip.contentUsAt(timeUs, MediaKind.VIDEO).coerceIn(clip.sourceStartUs, clip.sourceEndUs - 1)
}

/**
 * Inserts a [FREEZE_US] clip of [still] (a new IMAGE asset, appended) at [atUs].
 * - Before the clip when [atUs] is within [MIN_CLIP_US] of its own part's start: the still then
 *   takes the clip's transition, so the move into the clip's picture keeps its look.
 * - After it when within [MIN_CLIP_US] of its end.
 * - Otherwise the clip is split at [atUs] (the second part gets [splitId]) and the still goes
 *   between the parts.
 * The still keeps the clip's transform, grade and effects, and its placement at [atUs] with
 * opacity 1; never its keyframes, fades or transition.
 */
fun ProjectDocument.freezeFrame(clipId: String, atUs: Long, still: MediaAsset, stillClipId: String, splitId: String, nowMillis: Long): ProjectDocument {
    if (!canFreeze(clipId, atUs) || still.kind != MediaKind.IMAGE) return this
    if (assets.any { it.id == still.id } || hasItem(stillClipId)) return this
    val main = checkNotNull(timeline.mainTrack)
    val index = main.clips.indexOfFirst { it.id == clipId }
    val clip = main.clips[index]
    val own = main.ownPart(index)
    val frame = Clip(
        id = stillClipId,
        assetId = still.id,
        startUs = 0,
        sourceStartUs = 0,
        sourceEndUs = FREEZE_US,
        transform = clip.transform,
        grade = clip.grade,
        effects = clip.effects,
        placement = clip.placementAt(atUs, MediaKind.VIDEO).copy(opacity = 1f),
    )
    val withStill = copy(assets = assets + still)
    return when {
        atUs - own.first < MIN_CLIP_US -> {
            val clips = main.clips.toMutableList().apply {
                set(index, clip.copy(transitionIn = null))
                add(index, frame.copy(transitionIn = clip.transitionIn))
            }
            withStill.copy(timeline = timeline.replaced(main.id) { it.copy(clips = clips).packed() }, updatedAtMillis = nowMillis)
        }
        own.last + 1 - atUs < MIN_CLIP_US -> withStill.insertClip(frame, index + 1, nowMillis)
        else -> {
            if (splitId == stillClipId || hasItem(splitId)) return this
            val split = withStill.splitClip(clipId, atUs, splitId, nowMillis)
            if (split === withStill) this else split.insertClip(frame, index + 1, nowMillis)
        }
    }
}

/**
 * A video clip on MAIN or OVERLAY that is either already reversed (it can always go back, while
 * its original is in the project) or shows at most [MAX_REVERSE_US] of source.
 */
fun ProjectDocument.canReverse(clipId: String): Boolean {
    val track = timeline.trackOf(clipId) ?: return false
    if (track.kind != TrackKind.MAIN && track.kind != TrackKind.OVERLAY) return false
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return false
    if (asset(clip.assetId)?.kind != MediaKind.VIDEO) return false
    val from = clip.reversedFrom ?: return clip.sourceEndUs - clip.sourceStartUs <= MAX_REVERSE_US
    return asset(from.assetId)?.kind == MediaKind.VIDEO
}

/**
 * The clip plays [copy] (its trimmed source reversed, appended unless an asset has its uri) from
 * 0 for the same length, at the same speed; a copy a little shorter than the source shortens the
 * clip to it.
 * - reversedFrom records the original asset and range.
 * - Keyframes move to `sourceEndUs − atUs`, in order, each move keeping its easing; motion outside
 *   the trimmed source is cut at its edges.
 * - Volume, fades, effects, keying, placement and transition stay.
 * A clip that is already reversed is left alone: [restoreReversed] takes it back.
 */
fun ProjectDocument.reverseClip(clipId: String, copy: MediaAsset, nowMillis: Long): ProjectDocument {
    if (!canReverse(clipId) || copy.kind != MediaKind.VIDEO) return this
    val clip = timeline.clips.first { it.id == clipId }
    if (clip.reversedFrom != null) return this
    val known = assets.firstOrNull { it.kind == MediaKind.VIDEO && it.uri == copy.uri }
    if (known == null && assets.any { it.id == copy.id }) return this
    val used = known ?: copy
    val lengthUs = minOf(clip.sourceEndUs - clip.sourceStartUs, used.durationUs)
    if ((lengthUs / clip.speed.toDouble()).toLong() < MIN_CLIP_US) return this
    val withCopy = if (known == null) this.copy(assets = assets + copy) else this
    return withCopy.editClip(clipId, nowMillis) { current, _ ->
        current.copy(
            assetId = used.id,
            sourceStartUs = 0,
            sourceEndUs = lengthUs,
            keyframes = current.keyframes.mirrored(current.sourceStartUs, current.sourceEndUs, current.sourceEndUs, current.placement),
            reversedFrom = ReverseSource(current.assetId, current.sourceStartUs, current.sourceEndUs),
        )
    }
}

/**
 * Back to reversedFrom's asset. A trim of the copy to [a, b] becomes
 * [from.sourceEndUs − b, from.sourceEndUs − a], held within from's range; a trim that reaches the
 * copy's end reaches from's start. Keyframes are mapped back the same way, and reversedFrom is
 * cleared.
 */
fun ProjectDocument.restoreReversed(clipId: String, nowMillis: Long): ProjectDocument {
    val clip = timeline.clips.firstOrNull { it.id == clipId } ?: return this
    val from = clip.reversedFrom ?: return this
    if (asset(from.assetId)?.kind != MediaKind.VIDEO) return this
    val copyLengthUs = minOf(from.sourceEndUs - from.sourceStartUs, asset(clip.assetId)?.durationUs ?: 0L)
    return editClip(clipId, nowMillis) { current, _ ->
        val startUs = if (current.sourceEndUs >= copyLengthUs) from.sourceStartUs else from.sourceEndUs - current.sourceEndUs
        current.copy(
            assetId = from.assetId,
            sourceStartUs = startUs.coerceIn(from.sourceStartUs, from.sourceEndUs),
            sourceEndUs = (from.sourceEndUs - current.sourceStartUs).coerceIn(from.sourceStartUs, from.sourceEndUs),
            keyframes = current.keyframes.mirrored(0, from.sourceEndUs - from.sourceStartUs, from.sourceEndUs, current.placement),
            reversedFrom = null,
        )
    }
}
