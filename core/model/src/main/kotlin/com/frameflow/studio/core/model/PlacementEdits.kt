package com.frameflow.studio.core.model

import kotlin.math.abs
import kotlin.math.roundToLong

/** A keyframe is at the playhead when it is this close to it on the timeline. */
const val KEYFRAME_TOLERANCE_US = 20_000L

/** The source position at timeline [timeUs] for video (Part A's rounding); time since the start otherwise. */
fun Clip.contentUsAt(timeUs: Long, kind: MediaKind): Long =
    if (kind == MediaKind.IMAGE) timeUs - startUs else sourceStartUs + ((timeUs - startUs) * speed.toDouble()).toLong()

/** The timeline time showing content [contentUs]; the inverse of [contentUsAt], not held to the clip. */
fun Clip.timelineUsOf(contentUs: Long, kind: MediaKind): Long =
    if (kind == MediaKind.IMAGE) startUs + contentUs else startUs + ((contentUs - sourceStartUs) / speed.toDouble()).roundToLong()

/** Where the clip's picture sits at timeline [timeUs]. */
fun Clip.placementAt(timeUs: Long, kind: MediaKind): LayerPlacement = keyframes.placementAt(contentUsAt(timeUs, kind), placement)

/** Where the title sits at timeline [timeUs]. */
fun TextClip.placementAt(timeUs: Long): LayerPlacement = keyframes.placementAt(timeUs - startUs, placement)

/** Visual clips on MAIN or OVERLAY tracks, and titles; never sounds or caption cues. */
fun ProjectDocument.takesKeyframes(itemId: String): Boolean = keyed(itemId) != null

/** Where [itemId] sits at timeline [timeUs], or null when it takes no keyframes. */
fun ProjectDocument.placementAt(itemId: String, timeUs: Long): LayerPlacement? = keyed(itemId)?.placementAt(timeUs)

/** The keyframe within [KEYFRAME_TOLERANCE_US] of [timeUs], the nearest when there are two, or null. */
fun ProjectDocument.keyframeAt(itemId: String, timeUs: Long): Keyframe? {
    val item = keyed(itemId) ?: return null
    return item.keyframes
        .map { it to abs(item.timelineUsOf(it.atUs) - timeUs) }
        .filter { (_, distanceUs) -> distanceUs <= KEYFRAME_TOLERANCE_US }
        .minByOrNull { (_, distanceUs) -> distanceUs }
        ?.first
}

/** The timeline times of the item's keyframes that fall inside it, in order. */
fun ProjectDocument.keyframeTimes(itemId: String): List<Long> {
    val item = keyed(itemId) ?: return emptyList()
    return item.keyframes.filter { it.atUs in item.contentRange }.map { item.timelineUsOf(it.atUs) }
}

/**
 * With [timeUs] inside the item: removes the keyframe there, or adds one there with the current
 * placement (SMOOTH) while there are fewer than [MAX_KEYFRAMES]. Otherwise returns this.
 */
fun ProjectDocument.toggleKeyframe(itemId: String, timeUs: Long, nowMillis: Long): ProjectDocument {
    val item = keyed(itemId) ?: return this
    if (timeUs !in item.startUs..item.endUs) return this
    val existing = keyframeAt(itemId, timeUs)
    val keyframes = when {
        existing != null -> item.keyframes - existing
        item.keyframes.size < MAX_KEYFRAMES -> item.keyframes.withKeyframe(Keyframe(item.contentUsAt(timeUs), item.placementAt(timeUs)))
        else -> return this
    }
    return withMotion(item, keyframes, item.placement, nowMillis)
}

/**
 * Without keyframes, sets the item's own placement. With keyframes, sets the keyframe at
 * [timeUs], or adds one there if there are fewer than [MAX_KEYFRAMES] (otherwise returns this).
 * The placement is clamped; a main clip's opacity stays 1.
 */
fun ProjectDocument.setItemPlacement(itemId: String, placement: LayerPlacement, timeUs: Long, nowMillis: Long): ProjectDocument {
    val item = keyed(itemId) ?: return this
    val fitted = placement.clamped().let { if (item.track.kind == TrackKind.MAIN) it.copy(opacity = 1f) else it }
    if (item.keyframes.isEmpty()) return withMotion(item, emptyList(), fitted, nowMillis)
    val existing = keyframeAt(itemId, timeUs)
    val keyframes = when {
        existing != null -> item.keyframes.map { if (it == existing) it.copy(placement = fitted) else it }
        item.keyframes.size < MAX_KEYFRAMES && timeUs in item.startUs..item.endUs ->
            item.keyframes.withKeyframe(Keyframe(item.contentUsAt(timeUs), fitted))
        else -> return this
    }
    return withMotion(item, keyframes, item.placement, nowMillis)
}

/** Sets the easing of the keyframe at [timeUs]; without one there, returns this. */
fun ProjectDocument.setKeyframeEasing(itemId: String, timeUs: Long, easing: Easing, nowMillis: Long): ProjectDocument {
    val item = keyed(itemId) ?: return this
    val existing = keyframeAt(itemId, timeUs) ?: return this
    return withMotion(item, item.keyframes.map { if (it == existing) it.copy(easing = easing) else it }, item.placement, nowMillis)
}

/** A clip or title that takes keyframes, with the times its keyframes are measured in. */
private class Keyed(val track: Track, val clip: Clip?, val text: TextClip?, val kind: MediaKind) {
    val startUs: Long get() = clip?.startUs ?: checkNotNull(text).startUs
    val endUs: Long get() = clip?.endUs ?: checkNotNull(text).endUs
    val keyframes: List<Keyframe> get() = clip?.keyframes ?: checkNotNull(text).keyframes
    val placement: LayerPlacement get() = clip?.placement ?: checkNotNull(text).placement

    /** The content times the item shows. */
    val contentRange: LongRange
        get() = when {
            clip == null -> 0..checkNotNull(text).durationUs
            kind == MediaKind.IMAGE -> 0..clip.durationUs
            else -> clip.sourceStartUs..clip.sourceEndUs
        }

    fun contentUsAt(timeUs: Long): Long = clip?.contentUsAt(timeUs, kind) ?: (timeUs - startUs)

    fun timelineUsOf(contentUs: Long): Long = clip?.timelineUsOf(contentUs, kind) ?: (startUs + contentUs)

    fun placementAt(timeUs: Long): LayerPlacement = keyframes.placementAt(contentUsAt(timeUs), placement)
}

private fun ProjectDocument.keyed(itemId: String): Keyed? {
    val track = timeline.trackOf(itemId) ?: return null
    return when (track.kind) {
        TrackKind.MAIN, TrackKind.OVERLAY -> {
            val clip = track.clips.firstOrNull { it.id == itemId } ?: return null
            val asset = asset(clip.assetId)?.takeIf { it.isVisual } ?: return null
            Keyed(track, clip, null, asset.kind)
        }
        TrackKind.TEXT -> track.texts.firstOrNull { it.id == itemId }?.let { Keyed(track, null, it, MediaKind.IMAGE) }
        TrackKind.AUDIO, TrackKind.CAPTIONS -> null
    }
}

private fun List<Keyframe>.withKeyframe(keyframe: Keyframe): List<Keyframe> = (this + keyframe).sortedBy { it.atUs }

/** The item with [keyframes] and its own [placement]; one undo step. */
private fun ProjectDocument.withMotion(item: Keyed, keyframes: List<Keyframe>, placement: LayerPlacement, nowMillis: Long): ProjectDocument {
    item.clip?.let { clip -> return editClip(clip.id, nowMillis) { current, _ -> current.copy(keyframes = keyframes, placement = placement) } }
    val text = checkNotNull(item.text)
    val updated = text.copy(keyframes = keyframes, placement = placement)
    if (updated == text) return this
    return withLanes(timeline.replaced(item.track.id) { lane -> lane.copy(texts = lane.texts.map { if (it.id == text.id) updated else it }) }, nowMillis)
}
