package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TrackKind { MAIN, OVERLAY, AUDIO, TEXT, CAPTIONS }

/** How many tracks of this kind a project may hold. */
val TrackKind.maxTracks: Int
    get() = when (this) {
        TrackKind.MAIN -> 1
        TrackKind.OVERLAY -> 3
        TrackKind.AUDIO -> 6
        TrackKind.TEXT -> 6
        TrackKind.CAPTIONS -> 1
    }

/** A use of an asset on a track. All times are microseconds. */
@Serializable
data class Clip(
    val id: String,
    val assetId: String,
    /** Position on the timeline. */
    val startUs: Long,
    /** Trim-in point inside the source. */
    val sourceStartUs: Long,
    /** Trim-out point inside the source (exclusive). */
    val sourceEndUs: Long,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val transform: ClipTransform = ClipTransform(),
    val grade: ColorGrade = ColorGrade(),
    /** The sound rises from silence over this much timeline at the start. */
    val fadeInUs: Long = 0,
    /** The sound falls to silence over this much timeline at the end. */
    val fadeOutUs: Long = 0,
    /** On the main track: the transition from the clip before this one. */
    val transitionIn: Transition? = null,
    /** Where the picture sits in the frame when it has no keyframes. A main clip's opacity stays 1. */
    val placement: LayerPlacement = LayerPlacement(),
    /** The picture's motion, in content time (the source position for video, time since start for photos). */
    val keyframes: List<Keyframe> = emptyList(),
    /** Looks drawn over the picture after its colour, in order. */
    val effects: List<EffectChoice> = emptyList(),
    /** On an overlay track: a colour made transparent. */
    val chromaKey: ChromaKey? = null,
    /** On an overlay track: the part of the picture shown. */
    val mask: LayerMask? = null,
    /** When the clip plays a reversed copy: what it played before. */
    val reversedFrom: ReverseSource? = null,
) {
    // In double precision, so hours of media keep microsecond accuracy.
    val durationUs: Long get() = ((sourceEndUs - sourceStartUs) / speed.toDouble()).toLong()
    val endUs: Long get() = startUs + durationUs
}

/** What a reversed clip showed before Reverse: its asset and trimmed source range. */
@Serializable
data class ReverseSource(val assetId: String, val sourceStartUs: Long, val sourceEndUs: Long)

/**
 * This clip with each fade within 0..[MAX_FADE_US] and both together no longer than the clip: when
 * they are longer, both shrink in proportion, so the clip keeps the shape of its sound.
 */
fun Clip.withFadesFitted(): Clip {
    val fadeIn = fadeInUs.coerceIn(0, MAX_FADE_US)
    val fadeOut = fadeOutUs.coerceIn(0, MAX_FADE_US)
    val lengthUs = durationUs.coerceAtLeast(0)
    val (fittedIn, fittedOut) = if (fadeIn + fadeOut <= lengthUs) {
        fadeIn to fadeOut
    } else {
        val share = lengthUs.toDouble() / (fadeIn + fadeOut)
        (fadeIn * share).toLong() to (fadeOut * share).toLong()
    }
    return if (fittedIn == fadeInUs && fittedOut == fadeOutUs) this else copy(fadeInUs = fittedIn, fadeOutUs = fittedOut)
}

@Serializable
data class Track(
    val id: String,
    val kind: TrackKind,
    /** On MAIN, OVERLAY and AUDIO tracks. */
    val clips: List<Clip> = emptyList(),
    /** Silences a MAIN or AUDIO track. */
    val muted: Boolean = false,
    val locked: Boolean = false,
    /** Leaves an OVERLAY, TEXT or CAPTIONS track out of the picture. */
    val hidden: Boolean = false,
    /** On TEXT and CAPTIONS tracks. */
    val texts: List<TextClip> = emptyList(),
    /** On the CAPTIONS track: the look of every cue. */
    val captionStyle: CaptionStyle? = null,
) {
    val endUs: Long get() = maxOf(clips.maxOfOrNull { it.endUs } ?: 0L, texts.maxOfOrNull { it.endUs } ?: 0L)

    /**
     * The main track laid out. The first clip has no transition, every other transition is cut to
     * [transitionLimitUs] (and dropped when that leaves less than [Transition.MIN_US]), fades fit
     * their clips, and each clip starts where the one before ends, less its own transition.
     */
    fun packed(): Track {
        var cursorUs = 0L
        val laid = clips.mapIndexed { index, clip ->
            val transition = clip.transitionIn?.let { wanted ->
                val lengthUs = minOf(wanted.durationUs, transitionLimitUs(index))
                if (lengthUs < Transition.MIN_US) null else wanted.copy(durationUs = lengthUs)
            }
            val startUs = if (index == 0) 0L else cursorUs - (transition?.durationUs ?: 0L)
            clip.copy(startUs = startUs, transitionIn = transition).withFadesFitted().also { cursorUs = it.endUs }
        }
        return copy(clips = laid)
    }

    /**
     * The longest transition into clip [index]: half of the shorter of it and the clip before, at
     * most [Transition.MAX_US], so two transitions never overlap. Zero for the first clip.
     */
    fun transitionLimitUs(index: Int): Long {
        if (index <= 0 || index >= clips.size) return 0
        return (minOf(clips[index - 1].durationUs, clips[index].durationUs) / 2).coerceAtMost(Transition.MAX_US)
    }

    /** Where clip [index] plays alone, outside the transitions into and out of it. */
    fun ownPart(index: Int): LongRange {
        val clip = clips[index]
        val intoUs = clip.transitionIn?.durationUs ?: 0L
        val outOfUs = clips.getOrNull(index + 1)?.transitionIn?.durationUs ?: 0L
        return (clip.startUs + intoUs) until (clip.endUs - outOfUs)
    }
}

@Serializable
data class Timeline(val tracks: List<Track> = emptyList()) {
    val mainTrack: Track? get() = tracks.firstOrNull { it.kind == TrackKind.MAIN }

    /** The project's length: the end of the main track. Items past it are kept but not played. */
    val durationUs: Long get() = mainTrack?.endUs ?: 0L
    val clips: List<Clip> get() = tracks.flatMap { it.clips }

    /** Every title and caption cue. */
    val texts: List<TextClip> get() = tracks.flatMap { it.texts }
    val captionTrack: Track? get() = tracks.firstOrNull { it.kind == TrackKind.CAPTIONS }

    /** The track holding the clip or text [itemId]. */
    fun trackOf(itemId: String): Track? =
        tracks.firstOrNull { track -> track.clips.any { it.id == itemId } || track.texts.any { it.id == itemId } }
}

/** The main clip that plays alone at [atUs], outside any transition; Split acts on it. */
fun Timeline.mainClipAt(atUs: Long): Clip? {
    val main = mainTrack ?: return null
    return main.clips.indices.firstOrNull { atUs in main.ownPart(it) }?.let { main.clips[it] }
}
