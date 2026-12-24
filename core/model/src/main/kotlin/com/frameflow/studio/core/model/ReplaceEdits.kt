package com.frameflow.studio.core.model

import kotlin.math.roundToLong

/**
 * Puts the photo or video [asset] in place of main clip [clipId]'s media, as one edit.
 *
 * The clip keeps its id, place and length on the timeline, its volume, fades, transition, colour,
 * effects and placement. Its crop and turn reset, since they belonged to the old picture, and a
 * reversed clip forgets what it reversed.
 * - A video plays from its start at the clip's speed. One too short for that plays slower, to
 *   fill the clip, down to [MIN_SPEED]; shorter still, the replace is refused.
 * - A photo shows for the clip's length.
 * - Keyframes are cut at the old trim's edges and move in proportion from the old content to the
 *   new (a video's content time is its source position, a photo's the time since its start).
 * - An asset of the project with the same uri is used instead of a copy, and the old media leaves
 *   the project when no clip, reversed clip or photo layer uses it any more.
 *
 * Null when refused: no such main clip, media that is not a picture, a video too short, or other
 * media whose id is already in use.
 */
fun ProjectDocument.replaceClipMedia(clipId: String, asset: MediaAsset, nowMillis: Long): ProjectDocument? {
    val main = timeline.mainTrack ?: return null
    val clip = main.clips.firstOrNull { it.id == clipId } ?: return null
    val current = asset(clip.assetId) ?: return null
    if (!asset.isVisual || !current.isVisual) return null
    val used = assetFor(asset) ?: return null
    val lengthUs = clip.durationUs
    if (lengthUs <= 0) return null
    val oldWindow = if (current.kind == MediaKind.VIDEO) clip.sourceStartUs..clip.sourceEndUs else 0L..lengthUs
    val (speed, sourceEndUs) = if (used.kind == MediaKind.VIDEO) {
        val wantedUs = (lengthUs * clip.speed.toDouble()).roundToLong()
        if (used.durationUs >= wantedUs) {
            clip.speed to wantedUs
        } else {
            val slower = (used.durationUs.toDouble() / lengthUs).toFloat()
            if (used.durationUs <= 0 || slower < MIN_SPEED) return null
            slower to used.durationUs
        }
    } else {
        1f to lengthUs
    }
    val replaced = clip.copy(
        assetId = used.id,
        sourceStartUs = 0,
        sourceEndUs = sourceEndUs,
        speed = speed,
        transform = ClipTransform(),
        keyframes = clip.keyframes.cutTo(oldWindow, clip.placement).rescaled(oldWindow, 0L..sourceEndUs),
        reversedFrom = null,
    )
    val laid = main.copy(clips = main.clips.map { if (it.id == clipId) replaced else it }).packed()
    val edited = withAsset(used).let { it.copy(timeline = it.timeline.withTrack(laid), updatedAtMillis = nowMillis) }
    val unused = listOfNotNull(clip.assetId, clip.reversedFrom?.assetId).filter { it != used.id && !edited.uses(it) }
    return if (unused.isEmpty()) edited else edited.copy(assets = edited.assets.filterNot { it.id in unused })
}

private fun ProjectDocument.uses(assetId: String): Boolean =
    timeline.clips.any { it.assetId == assetId || it.reversedFrom?.assetId == assetId } ||
        photo.layers.any { it.assetId == assetId }

/**
 * [this] within content [window]: the keyframes inside it, and one at each edge that motion
 * crosses, with the placement there on the whole motion and the easing of the move it cuts.
 */
private fun List<Keyframe>.cutTo(window: LongRange, base: LayerPlacement): List<Keyframe> {
    if (isEmpty()) return this
    val inside = filter { it.atUs in window }
    val before = lastOrNull { it.atUs < window.first }
    val after = firstOrNull { it.atUs > window.last }
    val head = before?.takeIf { inside.firstOrNull()?.atUs != window.first }
        ?.let { Keyframe(window.first, placementAt(window.first, base), it.easing) }
    val tail = after?.takeIf { inside.lastOrNull()?.atUs != window.last }
        ?.let { Keyframe(window.last, placementAt(window.last, base), (inside.lastOrNull() ?: before)?.easing ?: it.easing) }
    return listOfNotNull(head) + inside + listOfNotNull(tail)
}

/** [this], inside [from], moved in proportion into [to]; a keyframe that would not come after the one before it is dropped. */
private fun List<Keyframe>.rescaled(from: LongRange, to: LongRange): List<Keyframe> {
    if (isEmpty()) return this
    val share = (to.last - to.first).toDouble() / (from.last - from.first)
    return map { it.copy(atUs = to.first + ((it.atUs - from.first) * share).roundToLong()) }
        .fold(emptyList()) { kept, keyframe -> if (kept.isNotEmpty() && keyframe.atUs <= kept.last().atUs) kept else kept + keyframe }
}
