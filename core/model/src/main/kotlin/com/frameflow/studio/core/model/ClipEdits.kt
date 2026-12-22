package com.frameflow.studio.core.model

import kotlin.math.ceil

/*
 * Timeline edits of single clips. Each returns a new document, or this same document when
 * the edit does not apply (an unknown clip, a speed for a photo) or would change nothing,
 * so callers can tell "nothing happened" with ===. The main track stays packed from zero.
 */

const val MIN_SPEED: Float = 0.25f
const val MAX_SPEED: Float = 4f
const val MAX_VOLUME: Float = 2f

/** Longest a photo can be shown: ten minutes. */
const val MAX_PHOTO_US: Long = 600_000_000

enum class TrimEdge { START, END }

/**
 * This clip with its [edge] moved by [deltaUs] of timeline (positive moves right). A video's
 * edge stays inside its media and leaves at least [MIN_CLIP_US] of timeline; a photo's length
 * stays between [MIN_CLIP_US] and [MAX_PHOTO_US]. The timeline's live drag uses this too.
 */
fun Clip.trimmedBy(edge: TrimEdge, deltaUs: Long, asset: MediaAsset): Clip = when (asset.kind) {
    MediaKind.IMAGE -> {
        val lengthUs = when (edge) {
            TrimEdge.START -> durationUs - deltaUs
            TrimEdge.END -> durationUs + deltaUs
        }.coerceIn(MIN_CLIP_US, MAX_PHOTO_US)
        copy(sourceStartUs = 0, sourceEndUs = lengthUs)
    }
    MediaKind.VIDEO -> {
        val minSourceUs = ceil(MIN_CLIP_US * speed.toDouble()).toLong()
        val sourceDeltaUs = (deltaUs * speed.toDouble()).toLong()
        when (edge) {
            TrimEdge.START -> copy(sourceStartUs = (sourceStartUs + sourceDeltaUs).clampedTo(0, sourceEndUs - minSourceUs))
            TrimEdge.END -> {
                val mediaEndUs = if (asset.durationUs > 0) asset.durationUs else sourceEndUs
                copy(sourceEndUs = (sourceEndUs + sourceDeltaUs).clampedTo(sourceStartUs + minSourceUs, mediaEndUs))
            }
        }
    }
    MediaKind.AUDIO -> this
}

fun ProjectDocument.trimClip(clipId: String, edge: TrimEdge, deltaUs: Long, nowMillis: Long): ProjectDocument =
    editClip(clipId, nowMillis) { clip, asset -> clip.trimmedBy(edge, deltaUs, asset) }

/** Whether [splitClip] can cut the clip at [atUs]: at least [MIN_CLIP_US] must stay on each side. */
fun ProjectDocument.canSplit(clipId: String, atUs: Long): Boolean {
    val clip = timeline.clips.firstOrNull { it.id == clipId } ?: return false
    val asset = asset(clip.assetId) ?: return false
    return asset.isVisual && atUs - clip.startUs >= MIN_CLIP_US && clip.endUs - atUs >= MIN_CLIP_US
}

/** Cuts the clip at timeline time [atUs]; the second part gets [newId]. Both keep speed, volume and transform. */
fun ProjectDocument.splitClip(clipId: String, atUs: Long, newId: String, nowMillis: Long): ProjectDocument {
    if (!canSplit(clipId, atUs)) return this
    val kind = timeline.clips.first { it.id == clipId }.let { checkNotNull(asset(it.assetId)).kind }
    return editTrackOf(clipId, nowMillis) { clips ->
        clips.flatMap { clip -> if (clip.id == clipId) clip.splitAt(atUs, newId, kind) else listOf(clip) }
    }
}

/** Puts a copy with [newId] right after the clip. */
fun ProjectDocument.duplicateClip(clipId: String, newId: String, nowMillis: Long): ProjectDocument =
    editTrackOf(clipId, nowMillis) { clips ->
        clips.flatMap { clip -> if (clip.id == clipId) listOf(clip, clip.copy(id = newId)) else listOf(clip) }
    }

/** Moves the clip to [toIndex] (kept in range) within its track. */
fun ProjectDocument.moveClip(clipId: String, toIndex: Int, nowMillis: Long): ProjectDocument =
    editTrackOf(clipId, nowMillis) { clips ->
        val moving = clips.first { it.id == clipId }
        clips.filterNot { it.id == clipId }.toMutableList().apply { add(toIndex.coerceIn(0, size), moving) }
    }

/** Video only; kept within [MIN_SPEED]..[MAX_SPEED]. */
fun ProjectDocument.setClipSpeed(clipId: String, speed: Float, nowMillis: Long): ProjectDocument {
    if (speed.isNaN()) return this
    return editClip(clipId, nowMillis) { clip, asset ->
        if (asset.kind == MediaKind.VIDEO) clip.copy(speed = speed.coerceIn(MIN_SPEED, MAX_SPEED)) else clip
    }
}

/** Video with sound only; kept within 0..[MAX_VOLUME]. */
fun ProjectDocument.setClipVolume(clipId: String, volume: Float, nowMillis: Long): ProjectDocument {
    if (volume.isNaN()) return this
    return editClip(clipId, nowMillis) { clip, asset ->
        if (asset.kind == MediaKind.VIDEO && asset.hasAudio) clip.copy(volume = volume.coerceIn(0f, MAX_VOLUME)) else clip
    }
}

/** Photos and videos; a transform that is not [ClipTransform.isValid] is refused. */
fun ProjectDocument.setClipTransform(clipId: String, transform: ClipTransform, nowMillis: Long): ProjectDocument {
    if (!transform.isValid) return this
    return editClip(clipId, nowMillis) { clip, asset -> if (asset.isVisual) clip.copy(transform = transform) else clip }
}

/** Photos and videos; a grade that is not [ColorGrade.isValid] is refused. */
fun ProjectDocument.setClipGrade(clipId: String, grade: ColorGrade, nowMillis: Long): ProjectDocument {
    if (!grade.isValid) return this
    return editClip(clipId, nowMillis) { clip, asset -> if (asset.isVisual) clip.copy(grade = grade) else clip }
}

/** The project's frame shape; resolution and frame rate stay. */
fun ProjectDocument.setCanvasAspect(ratio: AspectRatio, nowMillis: Long): ProjectDocument =
    if (ratio == canvas.aspectRatio) this else copy(canvas = canvas.copy(aspectRatio = ratio), updatedAtMillis = nowMillis)

private fun ProjectDocument.editClip(clipId: String, nowMillis: Long, change: (Clip, MediaAsset) -> Clip): ProjectDocument {
    val clip = timeline.clips.firstOrNull { it.id == clipId } ?: return this
    val asset = asset(clip.assetId) ?: return this
    val changed = change(clip, asset)
    if (changed == clip) return this
    return editTrackOf(clipId, nowMillis) { clips -> clips.map { if (it.id == clipId) changed else it } }
}

/** Rewrites the clips of the track holding [clipId]; the main track is repacked. */
private fun ProjectDocument.editTrackOf(
    clipId: String,
    nowMillis: Long,
    change: (List<Clip>) -> List<Clip>,
): ProjectDocument {
    val track = timeline.tracks.firstOrNull { candidate -> candidate.clips.any { it.id == clipId } } ?: return this
    val edited = track.copy(clips = change(track.clips)).let { if (it.kind == TrackKind.MAIN) it.packed() else it }
    if (edited == track) return this
    return copy(
        timeline = timeline.copy(tracks = timeline.tracks.map { if (it.id == track.id) edited else it }),
        updatedAtMillis = nowMillis,
    )
}

private fun Clip.splitAt(atUs: Long, newId: String, kind: MediaKind): List<Clip> {
    val offsetUs = atUs - startUs
    return if (kind == MediaKind.IMAGE) {
        listOf(
            copy(sourceStartUs = 0, sourceEndUs = offsetUs),
            copy(id = newId, sourceStartUs = 0, sourceEndUs = durationUs - offsetUs),
        )
    } else {
        val sourceSplitUs = sourceStartUs + (offsetUs * speed.toDouble()).toLong()
        listOf(copy(sourceEndUs = sourceSplitUs), copy(id = newId, sourceStartUs = sourceSplitUs))
    }
}

/** Like coerceIn, but an empty range gives [low] instead of throwing. */
private fun Long.clampedTo(low: Long, high: Long): Long = if (high < low) low else coerceIn(low, high)
