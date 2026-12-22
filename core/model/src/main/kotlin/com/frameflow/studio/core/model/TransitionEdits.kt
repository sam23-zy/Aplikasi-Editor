package com.frameflow.studio.core.model

/**
 * The longest transition the boundary before main clip [clipId] can hold: half of the shorter
 * neighbour, at most [Transition.MAX_US]. Zero for the first clip, a clip not on the main track,
 * and a boundary too short for [Transition.MIN_US].
 */
fun ProjectDocument.transitionLimitUs(clipId: String): Long {
    val main = timeline.mainTrack ?: return 0
    return main.limitBefore(main.clips.indexOfFirst { it.id == clipId })
}

/** Sets the transition into main clip [clipId], cut to its limit; null removes it. */
fun ProjectDocument.setTransition(clipId: String, transition: Transition?, nowMillis: Long): ProjectDocument {
    val main = timeline.mainTrack ?: return this
    val index = main.clips.indexOfFirst { it.id == clipId }
    if (index < 0) return this
    val fitted = transition?.fittedTo(main.limitBefore(index))
    if (main.clips[index].transitionIn == fitted) return this
    val clips = main.clips.mapIndexed { i, clip -> if (i == index) clip.copy(transitionIn = fitted) else clip }
    return copy(timeline = timeline.replaced(main.id) { main.copy(clips = clips).packed() }, updatedAtMillis = nowMillis)
}

/** Sets [transition] at every boundary of the main track, each cut to its own limit; null removes them all. */
fun ProjectDocument.setTransitionForAll(transition: Transition?, nowMillis: Long): ProjectDocument {
    val main = timeline.mainTrack ?: return this
    val clips = main.clips.mapIndexed { index, clip -> clip.copy(transitionIn = transition?.fittedTo(main.limitBefore(index))) }
    if (clips == main.clips) return this
    return copy(timeline = timeline.replaced(main.id) { main.copy(clips = clips).packed() }, updatedAtMillis = nowMillis)
}

private fun Track.limitBefore(index: Int): Long {
    if (index <= 0) return 0
    val limitUs = transitionLimitUs(index)
    return if (limitUs < Transition.MIN_US) 0 else limitUs
}

private fun Transition.fittedTo(limitUs: Long): Transition? =
    if (limitUs < Transition.MIN_US) null else copy(durationUs = durationUs.coerceIn(Transition.MIN_US, limitUs))
