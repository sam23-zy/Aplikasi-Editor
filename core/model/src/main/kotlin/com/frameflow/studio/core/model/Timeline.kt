package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TrackKind { MAIN, OVERLAY, AUDIO, TEXT }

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
) {
    // In double precision, so hours of media keep microsecond accuracy.
    val durationUs: Long get() = ((sourceEndUs - sourceStartUs) / speed.toDouble()).toLong()
    val endUs: Long get() = startUs + durationUs
}

@Serializable
data class Track(
    val id: String,
    val kind: TrackKind,
    val clips: List<Clip> = emptyList(),
    val muted: Boolean = false,
    val locked: Boolean = false,
    val hidden: Boolean = false,
) {
    val endUs: Long get() = clips.maxOfOrNull { it.endUs } ?: 0L

    /** Lays the clips out back to back from zero, keeping their order. */
    fun packed(): Track {
        var cursor = 0L
        return copy(
            clips = clips.map { clip ->
                clip.copy(startUs = cursor).also { cursor += it.durationUs }
            },
        )
    }
}

@Serializable
data class Timeline(val tracks: List<Track> = emptyList()) {
    val mainTrack: Track? get() = tracks.firstOrNull { it.kind == TrackKind.MAIN }
    val durationUs: Long get() = tracks.maxOfOrNull { it.endUs } ?: 0L
    val clips: List<Clip> get() = tracks.flatMap { it.clips }
}
