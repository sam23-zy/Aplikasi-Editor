package com.frameflow.studio.core.model

/*
 * Sound under the picture: music, effects and voice on audio lanes, fades, and the sound of a
 * video moved to a lane of its own. Each edit returns this same document when it does not apply.
 */

/** Whether the media has sound to play: a sound file, or a video with an audio track. */
val MediaAsset.hasSound: Boolean get() = kind == MediaKind.AUDIO || kind == MediaKind.VIDEO && hasAudio

/**
 * Adds the sound file [asset] at [atUs] on the first audio lane with room (or a new one). An asset
 * of the project with the same uri is used instead of a second copy. With [fitToProject] the clip
 * lasts as long as the sound or the rest of the project, whichever is shorter; at the end of the
 * project it keeps its own length.
 */
fun ProjectDocument.addAudio(
    asset: MediaAsset,
    atUs: Long,
    newId: String,
    newTrackId: () -> String,
    nowMillis: Long,
    fitToProject: Boolean = true,
): ProjectDocument {
    if (asset.kind != MediaKind.AUDIO) return this
    val known = assets.firstOrNull { it.kind == MediaKind.AUDIO && it.uri == asset.uri }
    if (known == null && assets.any { it.id == asset.id }) return this
    val used = known ?: asset
    if (used.durationUs < MIN_CLIP_US) return this
    val startUs = atUs.coerceAtLeast(0)
    val restUs = durationUs - startUs
    val lengthUs = if (fitToProject && restUs >= MIN_CLIP_US) minOf(used.durationUs, restUs) else used.durationUs
    val withAsset = if (known == null) copy(assets = assets + asset) else this
    val placed = withAsset.placeClip(TrackKind.AUDIO, Clip(newId, used.id, startUs, 0, lengthUs), newTrackId, nowMillis)
    return if (placed === withAsset) this else placed
}

/** Sets the fades of a clip with sound; they are fitted to the clip. */
fun ProjectDocument.setClipFades(clipId: String, fadeInUs: Long, fadeOutUs: Long, nowMillis: Long): ProjectDocument =
    editClip(clipId, nowMillis) { clip, asset ->
        if (asset.hasSound) clip.copy(fadeInUs = fadeInUs, fadeOutUs = fadeOutUs).withFadesFitted() else clip
    }

/**
 * Moves the sound of a video clip on the main track or an overlay lane to an audio lane at the
 * same time, with the same media, trims, speed, volume and fades, and silences the video. No file
 * is written.
 */
fun ProjectDocument.extractAudio(clipId: String, newId: String, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    val clip = timeline.tracks.filter { it.kind == TrackKind.MAIN || it.kind == TrackKind.OVERLAY }
        .firstNotNullOfOrNull { track -> track.clips.firstOrNull { it.id == clipId } } ?: return this
    val asset = asset(clip.assetId) ?: return this
    if (asset.kind != MediaKind.VIDEO || !asset.hasAudio || clip.volume <= 0f) return this
    val sound = Clip(
        id = newId,
        assetId = asset.id,
        startUs = clip.startUs,
        sourceStartUs = clip.sourceStartUs,
        sourceEndUs = clip.sourceEndUs,
        speed = clip.speed,
        volume = clip.volume,
        fadeInUs = clip.fadeInUs,
        fadeOutUs = clip.fadeOutUs,
    )
    val placed = placeClip(TrackKind.AUDIO, sound, newTrackId, nowMillis)
    if (placed === this) return this
    return placed.setClipVolume(clipId, 0f, nowMillis)
}
