package com.frameflow.studio.core.model

/**
 * How smart crop frames main clip [clipId]: its [placement] and the [keyframes] that follow the
 * faces through it (empty for a still framing). [followedFaces] is false when no face was found
 * and the clip is simply centred.
 */
data class ClipFraming(
    val clipId: String,
    val placement: LayerPlacement,
    val keyframes: List<Keyframe>,
    val followedFaces: Boolean,
)

/**
 * Puts each of [framings] on its main-track clip, as one edit: the clip's placement and keyframes
 * are replaced, at full opacity as main clips show, and keyframes outside what the clip shows are
 * dropped. A framing for a clip that is not on the main track, or whose placement or keyframes are
 * not valid, is skipped; with nothing to change, this document comes back.
 */
fun ProjectDocument.applyFramings(framings: List<ClipFraming>, nowMillis: Long): ProjectDocument {
    val main = timeline.mainTrack ?: return this
    val byClip = framings.associateBy { it.clipId }
    var changed = false
    val clips = main.clips.map { clip ->
        val framing = byClip[clip.id] ?: return@map clip
        val kind = asset(clip.assetId)?.takeIf { it.isVisual }?.kind ?: return@map clip
        val shown = if (kind == MediaKind.IMAGE) 0..clip.durationUs else clip.sourceStartUs..clip.sourceEndUs
        val placement = framing.placement.copy(opacity = 1f)
        val keyframes = framing.keyframes.filter { it.atUs in shown }.map { it.copy(placement = it.placement.copy(opacity = 1f)) }
        if (!placement.isValid || !keyframes.areValidKeyframes) return@map clip
        val framed = clip.copy(placement = placement, keyframes = keyframes)
        if (framed != clip) changed = true
        framed
    }
    if (!changed) return this
    return copy(timeline = timeline.withTrack(main.copy(clips = clips)), updatedAtMillis = nowMillis)
}
