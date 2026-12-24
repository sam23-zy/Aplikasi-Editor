package com.frameflow.studio.core.model

/** A frame added with less than this left before the project's end lasts [OVERLAY_PHOTO_US] instead. */
const val FRAME_MIN_REST_US = 500_000L

/**
 * Adds the frame picture [asset] over the whole picture, from [atUs] to the project's end, on the
 * first overlay lane with room, or a new one while there are fewer than 3. With less than
 * [FRAME_MIN_REST_US] left, or past the end, it lasts [OVERLAY_PHOTO_US]. An asset of the project
 * with the same uri is used instead of a copy. Returns this when nothing fits.
 */
fun ProjectDocument.addFrameOverlay(
    asset: MediaAsset,
    atUs: Long,
    newId: String,
    newTrackId: () -> String,
    nowMillis: Long,
): ProjectDocument {
    if (asset.kind != MediaKind.IMAGE) return this
    val used = assetFor(asset) ?: return this
    val startUs = atUs.coerceAtLeast(0)
    val restUs = durationUs - startUs
    val lengthUs = if (restUs >= FRAME_MIN_REST_US) restUs else OVERLAY_PHOTO_US
    val clip = Clip(id = newId, assetId = used.id, startUs = startUs, sourceStartUs = 0, sourceEndUs = lengthUs)
    val withAsset = withAsset(used)
    val placed = withAsset.placeClip(TrackKind.OVERLAY, clip, newTrackId, nowMillis)
    return if (placed === withAsset) this else placed
}

/**
 * Adds the card picture [asset] to the main track for [lengthUs], after the last clip that starts
 * at or before [atUs] (so after the clip under the playhead, last past the end, first on an empty
 * track). An asset of the project with the same uri is used instead of a copy. Returns this for
 * media that is not a picture, or a card shorter than [MIN_CLIP_US].
 */
fun ProjectDocument.addBackgroundCard(
    asset: MediaAsset,
    atUs: Long,
    lengthUs: Long,
    newId: String,
    nowMillis: Long,
): ProjectDocument {
    if (asset.kind != MediaKind.IMAGE || lengthUs < MIN_CLIP_US) return this
    if (timeline.clips.any { it.id == newId }) return this
    val used = assetFor(asset) ?: return this
    val main = timeline.mainTrack ?: Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN)
    val after = main.clips.indexOfLast { it.startUs <= atUs }
    val card = Clip(id = newId, assetId = used.id, startUs = 0, sourceStartUs = 0, sourceEndUs = lengthUs)
    val clips = main.clips.toMutableList().apply { add(after + 1, card) }
    val withAsset = withAsset(used)
    return withAsset.copy(timeline = withAsset.timeline.withTrack(main.copy(clips = clips).packed()), updatedAtMillis = nowMillis)
}

/** The colour behind clips that do not fill the frame. Only an opaque colour is taken; the same one changes nothing. */
fun ProjectDocument.setCanvasColor(argb: Long, nowMillis: Long): ProjectDocument {
    if (argb !in 0xFF000000..0xFFFFFFFF || argb == canvas.backgroundArgb) return this
    return copy(canvas = canvas.copy(backgroundArgb = argb), updatedAtMillis = nowMillis)
}

/**
 * The project's asset of [asset]'s kind and uri, else [asset] when its id is free; null when the
 * id already names other media.
 */
internal fun ProjectDocument.assetFor(asset: MediaAsset): MediaAsset? {
    val known = assets.firstOrNull { it.kind == asset.kind && it.uri == asset.uri }
    if (known != null) return known
    return asset.takeIf { assets.none { it.id == asset.id } }
}

/** This with [used] among its assets. */
internal fun ProjectDocument.withAsset(used: MediaAsset): ProjectDocument =
    if (assets.any { it.id == used.id }) this else copy(assets = assets + used)
