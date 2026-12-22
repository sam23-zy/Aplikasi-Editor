package com.frameflow.studio.core.model

/*
 * Pure edits of a ProjectDocument. Each returns a new document; the main track
 * is always kept contiguous from zero.
 */

private const val MAIN_TRACK_ID = "main"

/** Adds [newAssets] and places their clips after the existing ones on the main track. */
fun ProjectDocument.appendAssets(
    newAssets: List<MediaAsset>,
    photoDurationUs: Long,
    newId: () -> String,
    nowMillis: Long,
): ProjectDocument {
    require(photoDurationUs > 0) { "Photo duration must be positive" }
    val main = timeline.mainTrack ?: Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN)
    val added = newAssets.mapNotNull { asset ->
        val sourceEnd = when (asset.kind) {
            MediaKind.VIDEO -> asset.durationUs.takeIf { it > 0 }
            MediaKind.IMAGE -> photoDurationUs
            MediaKind.AUDIO -> null
        } ?: return@mapNotNull null
        Clip(id = newId(), assetId = asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = sourceEnd)
    }
    val updatedMain = main.copy(clips = main.clips + added).packed()
    return copy(
        assets = assets + newAssets.filter { candidate -> assets.none { it.id == candidate.id } },
        timeline = timeline.withTrack(updatedMain),
        updatedAtMillis = nowMillis,
    )
}

/** Removes a clip from whichever track holds it. */
fun ProjectDocument.removeClip(clipId: String, nowMillis: Long): ProjectDocument {
    val tracks = timeline.tracks.map { track ->
        if (track.clips.none { it.id == clipId }) {
            track
        } else {
            val remaining = track.copy(clips = track.clips.filterNot { it.id == clipId })
            if (track.kind == TrackKind.MAIN) remaining.packed() else remaining
        }
    }
    val selection = editorState.selectedClipId.takeUnless { it == clipId }
    return copy(
        timeline = timeline.copy(tracks = tracks),
        editorState = editorState.copy(selectedClipId = selection),
        updatedAtMillis = nowMillis,
    )
}

/**
 * Puts [clip] back on the main track at [index] (kept in range), for example to undo
 * [removeClip]. A clip that is already on the timeline is left alone.
 */
fun ProjectDocument.insertClip(clip: Clip, index: Int, nowMillis: Long): ProjectDocument {
    if (timeline.clips.any { it.id == clip.id }) return this
    val main = timeline.mainTrack ?: Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN)
    val clips = main.clips.toMutableList().apply { add(index.coerceIn(0, size), clip) }
    return copy(timeline = timeline.withTrack(main.copy(clips = clips).packed()), updatedAtMillis = nowMillis)
}

/**
 * Points an asset at new media of the same kind (for example after the
 * original file was moved). The asset keeps its id; video and sound clips that
 * now run past the end of the new media are shortened.
 */
fun ProjectDocument.relinkAsset(assetId: String, replacement: MediaAsset, nowMillis: Long): ProjectDocument {
    val current = requireNotNull(asset(assetId)) { "Unknown asset $assetId" }
    require(current.kind == replacement.kind) {
        "Cannot relink ${current.kind} to ${replacement.kind}"
    }
    val relinked = replacement.copy(id = assetId, importedAtMillis = current.importedAtMillis)
    val limitUs = relinked.durationUs
    val tracks = timeline.tracks.map { track ->
        if (relinked.kind == MediaKind.IMAGE || track.clips.none { it.assetId == assetId }) {
            track
        } else {
            val clamped = track.copy(
                clips = track.clips.map { clip ->
                    if (clip.assetId != assetId) clip else clip.clampedTo(limitUs).withFadesFitted()
                },
            )
            if (track.kind == TrackKind.MAIN) clamped.packed() else clamped
        }
    }
    return copy(
        assets = assets.map { if (it.id == assetId) relinked else it },
        timeline = timeline.copy(tracks = tracks),
        updatedAtMillis = nowMillis,
    )
}

fun ProjectDocument.renamed(name: String, nowMillis: Long): ProjectDocument {
    val trimmed = name.trim()
    require(trimmed.isNotEmpty()) { "Project name cannot be blank" }
    return copy(name = trimmed, updatedAtMillis = nowMillis)
}

/** Editor position is not a content change, so the edit time is kept. */
fun ProjectDocument.withEditorState(state: EditorState): ProjectDocument = copy(editorState = state)

private fun Timeline.withTrack(track: Track): Timeline =
    if (tracks.any { it.id == track.id }) {
        copy(tracks = tracks.map { if (it.id == track.id) track else it })
    } else {
        copy(tracks = listOf(track) + tracks)
    }

private fun Clip.clampedTo(limitUs: Long): Clip {
    if (limitUs <= 0) return this
    val end = sourceEndUs.coerceAtMost(limitUs)
    val start = sourceStartUs.coerceAtMost((end - MIN_CLIP_US).coerceAtLeast(0))
    return copy(sourceStartUs = start, sourceEndUs = end)
}

/** Shortest clip a trim may leave behind. */
const val MIN_CLIP_US: Long = 100_000
