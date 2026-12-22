package com.frameflow.studio.core.model

/*
 * The CAPTIONS track: cues of words in time order that never overlap, all drawn in the track's
 * CaptionStyle. Each edit returns this same document when it does not apply or changes nothing.
 */

/** The caption cues in time order. */
val ProjectDocument.captions: List<TextClip>
    get() = timeline.captionTrack?.texts?.sortedBy { it.startUs }.orEmpty()

/**
 * Whether a cue can start at [atUs]: not inside a cue, and with at least
 * [TextClip.CAPTION_MIN_ADD_US] before the next one.
 */
fun ProjectDocument.canAddCaption(atUs: Long): Boolean {
    if (atUs < 0) return false
    val cues = captions
    if (cues.any { atUs >= it.startUs && atUs < it.endUs }) return false
    val nextUs = cues.firstOrNull { it.startUs > atUs }?.startUs ?: return true
    return nextUs - atUs >= TextClip.CAPTION_MIN_ADD_US
}

/** Adds a cue at [atUs] lasting [TextClip.CAPTION_DEFAULT_US], or until the next cue when that is sooner. */
fun ProjectDocument.addCaption(atUs: Long, newId: String, text: String, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    if (!canAddCaption(atUs)) return this
    val roomUs = captions.firstOrNull { it.startUs > atUs }?.let { it.startUs - atUs } ?: Long.MAX_VALUE
    val cue = TextClip(newId, atUs, minOf(TextClip.CAPTION_DEFAULT_US, roomUs), text.cutToCodePoints(TextClip.MAX_CUE_TEXT))
    return placeText(TrackKind.CAPTIONS, cue, newTrackId, nowMillis)
}

/** The words of cue [id], cut to [TextClip.MAX_CUE_TEXT] characters. */
fun ProjectDocument.setCaptionText(id: String, text: String, nowMillis: Long): ProjectDocument =
    editCue(id, nowMillis) { cue, _, _ -> cue.copy(text = text.cutToCodePoints(TextClip.MAX_CUE_TEXT)) }

/** Moves the start of cue [id] to [atUs], after the cue before it and at least [MIN_CLIP_US] before its own end. */
fun ProjectDocument.setCaptionStart(id: String, atUs: Long, nowMillis: Long): ProjectDocument =
    editCue(id, nowMillis) { cue, previousEndUs, _ ->
        val startUs = atUs.clampedTo(maxOf(previousEndUs, cue.endUs - MAX_ITEM_US), cue.endUs - MIN_CLIP_US)
        cue.copy(startUs = startUs, durationUs = cue.endUs - startUs)
    }

/** Moves the end of cue [id] to [atUs], at least [MIN_CLIP_US] after its start and no later than the next cue. */
fun ProjectDocument.setCaptionEnd(id: String, atUs: Long, nowMillis: Long): ProjectDocument =
    editCue(id, nowMillis) { cue, _, nextStartUs ->
        val latestUs = minOf(nextStartUs ?: Long.MAX_VALUE, cue.startUs + MAX_ITEM_US)
        cue.copy(durationUs = atUs.clampedTo(cue.startUs + MIN_CLIP_US, latestUs) - cue.startUs)
    }

/** Moves every cue by [deltaUs], never the first one before zero. */
fun ProjectDocument.shiftCaptions(deltaUs: Long, nowMillis: Long): ProjectDocument {
    val track = timeline.captionTrack ?: return this
    val firstUs = track.texts.minOfOrNull { it.startUs } ?: return this
    val shiftUs = deltaUs.coerceAtLeast(-firstUs)
    if (shiftUs == 0L) return this
    return withLanes(timeline.replaced(track.id) { it.copy(texts = it.texts.map { cue -> cue.copy(startUs = cue.startUs + shiftUs) }) }, nowMillis)
}

/** The look of every cue; an invalid style changes nothing. */
fun ProjectDocument.setCaptionStyle(style: CaptionStyle, nowMillis: Long): ProjectDocument {
    val track = timeline.captionTrack ?: return this
    if (!style.isValid || track.captionStyle == style) return this
    return copy(timeline = timeline.replaced(track.id) { it.copy(captionStyle = style) }, updatedAtMillis = nowMillis)
}

/**
 * Puts [cues] on the caption track, in place of the cues there with [replace], else among them.
 * Together they follow the rules of [Srt.parse]: in time order, an overlapping cue ends where the
 * next starts, or is joined with it when that would leave it too short; at most [Srt.MAX_CUES] are
 * kept. Cues already there keep their ids; new ones get [newId]. A new caption track has the
 * default [CaptionStyle].
 */
fun ProjectDocument.importCaptions(
    cues: List<Cue>,
    replace: Boolean,
    newId: () -> String,
    newTrackId: () -> String,
    nowMillis: Long,
): ProjectDocument {
    val track = timeline.captionTrack
    val kept = if (replace) emptyList() else captions
    val incoming = cues.filter { it.startUs >= 0 && it.endUs > it.startUs }
        .map { it.copy(text = it.text.cutToCodePoints(TextClip.MAX_CUE_TEXT)) }
    val (arranged, _) = arrangeCues(
        kept.map { it.id to Cue(it.startUs, it.endUs, it.text) } + incoming.map { null to it },
    ) { earlier: String?, later: String? -> earlier ?: later }
    val used = timeline.tracks.filter { it.kind != TrackKind.CAPTIONS }.flatMap { it.spans() }.map { it.id }.toMutableSet()
    used += kept.map { it.id }
    val texts = arranged.map { (id, cue) ->
        val cueId = id ?: newId().takeIf { used.add(it) } ?: return this
        TextClip(cueId, cue.startUs, cue.endUs - cue.startUs, cue.text)
    }
    val lanes = when {
        track != null -> timeline.replaced(track.id) { it.copy(texts = texts) }
        texts.isEmpty() -> return this
        else -> {
            val trackId = newTrackId().takeUnless { id -> timeline.tracks.any { it.id == id } } ?: return this
            timeline.withNewTrack(Track(trackId, TrackKind.CAPTIONS, texts = texts, captionStyle = CaptionStyle()))
        }
    }
    return withLanes(lanes, nowMillis)
}

/** Changes cue [id], given the end of the cue before it (or zero) and the start of the next one. */
private fun ProjectDocument.editCue(
    id: String,
    nowMillis: Long,
    change: (cue: TextClip, previousEndUs: Long, nextStartUs: Long?) -> TextClip,
): ProjectDocument {
    val track = timeline.captionTrack ?: return this
    val cues = track.texts.sortedBy { it.startUs }
    val index = cues.indexOfFirst { it.id == id }
    if (index < 0) return this
    val changed = change(cues[index], cues.getOrNull(index - 1)?.endUs ?: 0L, cues.getOrNull(index + 1)?.startUs)
    if (changed == cues[index]) return this
    return withLanes(timeline.replaced(track.id) { it.copy(texts = it.texts.map { cue -> if (cue.id == id) changed else cue }) }, nowMillis)
}
