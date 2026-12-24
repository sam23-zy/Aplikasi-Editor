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

/** Longest a text, a caption cue or any other item without a source can last: ten minutes, as a photo. */
const val MAX_ITEM_US: Long = MAX_PHOTO_US

/** Longest fade in or fade out. */
const val MAX_FADE_US: Long = 10_000_000

/** The shortest scene Scenes makes: a cut closer than this to a clip's ends or to the cut before is left out. */
const val MIN_SCENE_US: Long = 500_000

/** The shortest clip Scenes looks through. */
const val MIN_SCENES_CLIP_US: Long = 1_000_000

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
        // A photo's keyframes count from its start, so moving the start moves them back by as much.
        val moved = if (edge == TrimEdge.START) keyframes.startMovedBy(durationUs - lengthUs, placement) else keyframes
        copy(sourceStartUs = 0, sourceEndUs = lengthUs, keyframes = moved)
    }
    MediaKind.VIDEO, MediaKind.AUDIO -> {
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
}

fun ProjectDocument.trimClip(clipId: String, edge: TrimEdge, deltaUs: Long, nowMillis: Long): ProjectDocument =
    editClip(clipId, nowMillis) { clip, asset -> clip.trimmedBy(edge, deltaUs, asset) }

/**
 * Whether [splitClip] can cut the clip at [atUs]: at least [MIN_CLIP_US] must stay on each side,
 * and a main clip is never cut inside a transition into or out of it.
 */
fun ProjectDocument.canSplit(clipId: String, atUs: Long): Boolean {
    val track = timeline.trackOf(clipId) ?: return false
    val index = track.clips.indexOfFirst { it.id == clipId }
    if (index < 0) return false
    val clip = track.clips[index]
    if (asset(clip.assetId) == null) return false
    val part = if (track.kind == TrackKind.MAIN) track.ownPart(index) else clip.startUs until clip.endUs
    return atUs - part.first >= MIN_CLIP_US && part.last + 1 - atUs >= MIN_CLIP_US
}

/**
 * Cuts the clip at timeline time [atUs]; the second part gets [newId]. Both keep speed, volume and
 * transform; the first keeps the transition and fade-in, the second the fade-out.
 */
fun ProjectDocument.splitClip(clipId: String, atUs: Long, newId: String, nowMillis: Long): ProjectDocument {
    if (!canSplit(clipId, atUs)) return this
    val kind = timeline.clips.first { it.id == clipId }.let { checkNotNull(asset(it.assetId)).kind }
    return editTrackOf(clipId, nowMillis) { clips ->
        clips.flatMap { clip -> if (clip.id == clipId) clip.splitAt(atUs, newId, kind) else listOf(clip) }
    }
}

/**
 * Cuts the clip at every time of [timesUs] in one edit, the parts after the cuts taking [newIds] in
 * order. A time [splitClip] could not cut at (too near an end, a cut or a transition) is left out
 * without using an id; with none left, the document is this same one.
 */
fun ProjectDocument.splitClipAtAll(clipId: String, timesUs: List<Long>, newIds: List<String>, nowMillis: Long): ProjectDocument {
    require(newIds.size >= timesUs.size) { "An id for each part" }
    var document = this
    // The part still to cut: after each cut, the one after it.
    var cutting = clipId
    var used = 0
    for (atUs in timesUs.sorted().distinct()) {
        val next = document.splitClip(cutting, atUs, newIds[used], nowMillis)
        if (next !== document) {
            document = next
            cutting = newIds[used++]
        }
    }
    return document
}

/**
 * The timeline times to cut this clip at for the scene changes [sourceCutsUs] of its media: each
 * cut inside its trimmed source, mapped through its speed to the first time whose source is on or
 * after the cut, so the part after a cut starts on the new shot's frame. A cut closer than
 * [MIN_SCENE_US] to the clip's ends or to the cut kept before it is left out. In order.
 */
fun Clip.sceneSplitTimes(sourceCutsUs: List<Long>): List<Long> {
    val rate = speed.toDouble()
    val kept = mutableListOf<Long>()
    for (cutUs in sourceCutsUs.sorted()) {
        if (cutUs <= sourceStartUs || cutUs >= sourceEndUs) continue
        var atUs = startUs + ceil((cutUs - sourceStartUs) / rate).toLong()
        // Split maps the time back to source as this does; rounding must never land before the cut.
        while (sourceStartUs + ((atUs - startUs) * rate).toLong() < cutUs) atUs++
        if (atUs - startUs < MIN_SCENE_US || endUs - atUs < MIN_SCENE_US) continue
        if (kept.isNotEmpty() && atUs - kept.last() < MIN_SCENE_US) continue
        kept += atUs
    }
    return kept
}

/** Puts a copy with [newId] right after the clip; the copy has no transition into it. */
fun ProjectDocument.duplicateClip(clipId: String, newId: String, nowMillis: Long): ProjectDocument =
    editTrackOf(clipId, nowMillis) { clips ->
        clips.flatMap { clip -> if (clip.id == clipId) listOf(clip, clip.copy(id = newId, transitionIn = null)) else listOf(clip) }
    }

/** Moves the clip to [toIndex] (kept in range) within its track. */
fun ProjectDocument.moveClip(clipId: String, toIndex: Int, nowMillis: Long): ProjectDocument =
    editTrackOf(clipId, nowMillis) { clips ->
        val moving = clips.first { it.id == clipId }
        clips.filterNot { it.id == clipId }.toMutableList().apply { add(toIndex.coerceIn(0, size), moving) }
    }

/**
 * Video and sound; kept within [MIN_SPEED]..[MAX_SPEED]. On a lane a clip is never slowed so far
 * that it runs into the next item.
 */
fun ProjectDocument.setClipSpeed(clipId: String, speed: Float, nowMillis: Long): ProjectDocument {
    if (speed.isNaN()) return this
    val track = timeline.trackOf(clipId) ?: return this
    val nextStartUs = if (track.kind == TrackKind.MAIN) null else track.nextStartAfter(clipId)
    return editClip(clipId, nowMillis) { clip, asset ->
        if (asset.kind != MediaKind.VIDEO && asset.kind != MediaKind.AUDIO) return@editClip clip
        val slowest = nextStartUs?.let { clip.slowestSpeedEndingBy(it) } ?: MIN_SPEED
        clip.copy(speed = speed.coerceIn(MIN_SPEED, MAX_SPEED).coerceAtLeast(slowest).coerceAtMost(MAX_SPEED))
    }
}

/** Clips with sound only; kept within 0..[MAX_VOLUME]. */
fun ProjectDocument.setClipVolume(clipId: String, volume: Float, nowMillis: Long): ProjectDocument {
    if (volume.isNaN()) return this
    return editClip(clipId, nowMillis) { clip, asset ->
        if (asset.hasSound) clip.copy(volume = volume.coerceIn(0f, MAX_VOLUME)) else clip
    }
}

/** The slowest speed at which this clip still ends by [limitUs], to the precision of a Float. */
private fun Clip.slowestSpeedEndingBy(limitUs: Long): Float {
    val roomUs = limitUs - startUs
    if (roomUs <= 0) return MAX_SPEED
    var speed = ((sourceEndUs - sourceStartUs).toDouble() / roomUs).toFloat().coerceAtLeast(Float.MIN_VALUE)
    while (copy(speed = speed).endUs > limitUs) speed = Math.nextUp(speed)
    while (true) {
        val slower = Math.nextDown(speed)
        if (slower <= 0f || copy(speed = slower).endUs > limitUs) break
        speed = slower
    }
    return speed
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

internal fun ProjectDocument.editClip(clipId: String, nowMillis: Long, change: (Clip, MediaAsset) -> Clip): ProjectDocument {
    val clip = timeline.clips.firstOrNull { it.id == clipId } ?: return this
    val asset = asset(clip.assetId) ?: return this
    val changed = change(clip, asset)
    if (changed == clip) return this
    return editTrackOf(clipId, nowMillis) { clips -> clips.map { if (it.id == clipId) changed else it } }
}

/** Rewrites the clips of the track holding [clipId] with their fades fitted; the main track is repacked. */
private fun ProjectDocument.editTrackOf(
    clipId: String,
    nowMillis: Long,
    change: (List<Clip>) -> List<Clip>,
): ProjectDocument {
    val track = timeline.tracks.firstOrNull { candidate -> candidate.clips.any { it.id == clipId } } ?: return this
    val changed = track.copy(clips = change(track.clips))
    val edited = if (changed.kind == TrackKind.MAIN) changed.packed() else changed.copy(clips = changed.clips.map { it.withFadesFitted() })
    if (edited == track) return this
    return copy(
        timeline = timeline.copy(tracks = timeline.tracks.map { if (it.id == track.id) edited else it }),
        updatedAtMillis = nowMillis,
    )
}

private fun Clip.splitAt(atUs: Long, newId: String, kind: MediaKind): List<Clip> {
    val offsetUs = atUs - startUs
    val (first, second) = if (kind == MediaKind.IMAGE) {
        val (firstKeys, secondKeys) = keyframes.splitAt(offsetUs, placement, -offsetUs)
        copy(sourceStartUs = 0, sourceEndUs = offsetUs, keyframes = firstKeys) to
            copy(sourceStartUs = 0, sourceEndUs = durationUs - offsetUs, keyframes = secondKeys)
    } else {
        val sourceSplitUs = sourceStartUs + (offsetUs * speed.toDouble()).toLong()
        val (firstKeys, secondKeys) = keyframes.splitAt(sourceSplitUs, placement, 0)
        copy(sourceEndUs = sourceSplitUs, keyframes = firstKeys) to copy(sourceStartUs = sourceSplitUs, keyframes = secondKeys)
    }
    return listOf(
        first.copy(fadeOutUs = 0),
        second.copy(id = newId, startUs = atUs, transitionIn = null, fadeInUs = 0),
    )
}

/** Like coerceIn, but an empty range gives [low] instead of throwing. */
internal fun Long.clampedTo(low: Long, high: Long): Long = if (high < low) low else coerceIn(low, high)
