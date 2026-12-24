package com.frameflow.studio.core.model

/** How long a photo overlay lasts when it is added. */
const val OVERLAY_PHOTO_US = 3_000_000L

/** Where a new overlay sits: centred, at half size. */
val DEFAULT_OVERLAY_PLACEMENT = LayerPlacement(scale = 0.5f)

/**
 * Adds the visual [asset] at [atUs] on the first overlay lane with room, or a new one while there
 * are fewer than 3, centred at half size. A photo lasts [OVERLAY_PHOTO_US]. A video lasts its
 * length, up to the project end; at the end, or past it, it keeps its own length. An asset of
 * the project with the same uri is used instead of a copy. Returns this when nothing fits.
 */
fun ProjectDocument.addOverlay(asset: MediaAsset, atUs: Long, newId: String, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    if (!asset.isVisual) return this
    val known = assets.firstOrNull { it.kind == asset.kind && it.uri == asset.uri }
    if (known == null && assets.any { it.id == asset.id }) return this
    val used = known ?: asset
    val startUs = atUs.coerceAtLeast(0)
    val lengthUs = if (used.kind == MediaKind.IMAGE) {
        OVERLAY_PHOTO_US
    } else {
        val restUs = durationUs - startUs
        if (restUs >= MIN_CLIP_US) minOf(used.durationUs, restUs) else used.durationUs
    }
    if (lengthUs < MIN_CLIP_US) return this
    val clip = Clip(id = newId, assetId = used.id, startUs = startUs, sourceStartUs = 0, sourceEndUs = lengthUs, placement = DEFAULT_OVERLAY_PLACEMENT)
    val withAsset = if (known == null) copy(assets = assets + asset) else this
    val placed = withAsset.placeClip(TrackKind.OVERLAY, clip, newTrackId, nowMillis)
    return if (placed === withAsset) this else placed
}

/** Visual clips on MAIN or OVERLAY only, and only lists that areValidEffects(forPhoto = false). */
fun ProjectDocument.setClipEffects(clipId: String, effects: List<EffectChoice>, nowMillis: Long): ProjectDocument {
    if (!effects.areValidEffects(forPhoto = false) || !isPictureLayer(clipId)) return this
    return editClip(clipId, nowMillis) { clip, _ -> clip.copy(effects = effects) }
}

/** OVERLAY clips only; null removes the key, and a key that is not valid is refused. */
fun ProjectDocument.setClipChromaKey(clipId: String, key: ChromaKey?, nowMillis: Long): ProjectDocument {
    if (key?.isValid == false || timeline.trackOf(clipId)?.kind != TrackKind.OVERLAY) return this
    return editClip(clipId, nowMillis) { clip, _ -> clip.copy(chromaKey = key) }
}

/** OVERLAY clips only; null removes the mask, and a mask that is not valid is refused. */
fun ProjectDocument.setClipMask(clipId: String, mask: LayerMask?, nowMillis: Long): ProjectDocument {
    if (mask?.isValid == false || timeline.trackOf(clipId)?.kind != TrackKind.OVERLAY) return this
    return editClip(clipId, nowMillis) { clip, _ -> clip.copy(mask = mask) }
}

/** A photo or video clip on the main track or an overlay lane. */
private fun ProjectDocument.isPictureLayer(clipId: String): Boolean {
    val track = timeline.trackOf(clipId) ?: return false
    if (track.kind != TrackKind.MAIN && track.kind != TrackKind.OVERLAY) return false
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return false
    return asset(clip.assetId)?.isVisual == true
}

/**
 * Shows the image [asset] in photo overlay [clipId] in place of its picture, as when its background
 * is cut away; everything else about the overlay stays. An asset of the project with the same uri
 * is used instead of a copy, and the old picture leaves the project when nothing else uses it.
 * Refused for a main clip, a video overlay, anything but an image, or other media whose id is
 * already in use.
 */
fun ProjectDocument.swapOverlayPicture(clipId: String, asset: MediaAsset, nowMillis: Long): ProjectDocument {
    if (asset.kind != MediaKind.IMAGE) return this
    val track = timeline.tracks.firstOrNull { lane -> lane.kind == TrackKind.OVERLAY && lane.clips.any { it.id == clipId } } ?: return this
    val clip = track.clips.first { it.id == clipId }
    if (asset(clip.assetId)?.kind != MediaKind.IMAGE) return this
    val used = assetFor(asset) ?: return this
    if (used.id == clip.assetId) return this
    val swapped = track.copy(clips = track.clips.map { if (it.id == clipId) it.copy(assetId = used.id) else it })
    val edited = withAsset(used).let { it.copy(timeline = it.timeline.withTrack(swapped), updatedAtMillis = nowMillis) }
    return edited.withoutUnused(listOf(clip.assetId))
}
