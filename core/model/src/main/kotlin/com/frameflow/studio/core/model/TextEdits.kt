package com.frameflow.studio.core.model

/** Adds the title [text] at its own time on the top text lane with room, or on a new top lane. */
fun ProjectDocument.addText(text: TextClip, newTrackId: () -> String, nowMillis: Long): ProjectDocument {
    val fitted = text.copy(text = text.text.cutToCodePoints(TextClip.MAX_TEXT), placement = text.placement.clamped())
    if (!fitted.isValidFor(TrackKind.TEXT)) return this
    return placeText(TrackKind.TEXT, fitted, newTrackId, nowMillis)
}

/**
 * Gives the title with [text]'s id the words, style, placement and animation of [text]; its times
 * stay. Words are cut to [TextClip.MAX_TEXT] characters and the placement is brought into range; an
 * invalid style or animation changes nothing.
 */
fun ProjectDocument.updateText(text: TextClip, nowMillis: Long): ProjectDocument {
    val track = timeline.trackOf(text.id)?.takeIf { it.kind == TrackKind.TEXT } ?: return this
    if (!text.style.isValid || !text.animation.isValid) return this
    val old = track.texts.first { it.id == text.id }
    val updated = old.copy(
        text = text.text.cutToCodePoints(TextClip.MAX_TEXT),
        style = text.style,
        placement = text.placement.clamped(),
        animation = text.animation,
    )
    if (updated == old) return this
    return withLanes(timeline.replaced(track.id) { lane -> lane.copy(texts = lane.texts.map { if (it.id == text.id) updated else it }) }, nowMillis)
}
