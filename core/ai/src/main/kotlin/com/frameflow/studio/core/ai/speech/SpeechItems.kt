package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TrackKind
import kotlin.math.roundToLong

/**
 * A stretch of a project's sound to listen to: source [sourceStartUs] to [sourceEndUs] of asset
 * [assetId], played from [timelineStartUs] at [speed].
 */
data class SpeechItem(
    val clipId: String,
    val assetId: String,
    val sourceStartUs: Long,
    val sourceEndUs: Long,
    val timelineStartUs: Long,
    val speed: Float,
) {
    val sourceLengthUs: Long get() = sourceEndUs - sourceStartUs

    // As Clip.durationUs works it out.
    val timelineEndUs: Long get() = timelineStartUs + (sourceLengthUs / speed.toDouble()).toLong()
}

/** The parts of a project that may hold speech. */
object SpeechItems {
    /** An hour of sound: the most captions listen to. */
    const val MAX_TOTAL_US = 3_600_000_000L

    /** Project files of the person's own voice: recordings and voiceovers. */
    private val OWN_VOICE_PREFIXES = listOf("rec-", "voiceover-")

    /**
     * The sound that is heard in [document], in timeline order: video sound on the main track and
     * overlay lanes, and on audio lanes the sound taken from a video, recordings and voiceovers.
     * Music and sound effects are left out, as is anything silenced, hidden, reversed or after the
     * end; a clip crossing the end is cut there.
     */
    fun of(document: ProjectDocument): List<SpeechItem> {
        val lengthUs = document.durationUs
        return document.timeline.tracks.flatMap { track ->
            val heard = when (track.kind) {
                TrackKind.MAIN, TrackKind.AUDIO -> !track.muted
                TrackKind.OVERLAY -> !track.hidden
                TrackKind.TEXT, TrackKind.CAPTIONS -> false
            }
            if (!heard) emptyList() else track.clips.mapNotNull { item(document, track.kind, it, lengthUs) }
        }.sortedBy { it.timelineStartUs }
    }

    /** The sound to listen to: the sum of the items' source lengths. */
    fun totalUs(items: List<SpeechItem>): Long = items.sumOf { it.sourceLengthUs }

    private fun item(document: ProjectDocument, kind: TrackKind, clip: Clip, lengthUs: Long): SpeechItem? {
        val asset = document.asset(clip.assetId) ?: return null
        if (clip.volume <= 0f || clip.reversedFrom != null || !(clip.speed > 0f)) return null
        val videoSound = asset.kind == MediaKind.VIDEO && asset.hasAudio
        val listened = when (kind) {
            TrackKind.AUDIO -> videoSound || asset.kind == MediaKind.AUDIO && isOwnVoice(asset.uri)
            else -> videoSound
        }
        if (!listened || clip.startUs >= lengthUs) return null
        val sourceEndUs = if (clip.endUs <= lengthUs) {
            clip.sourceEndUs
        } else {
            (clip.sourceStartUs + ((lengthUs - clip.startUs) * clip.speed.toDouble()).roundToLong()).coerceAtMost(clip.sourceEndUs)
        }
        if (sourceEndUs <= clip.sourceStartUs) return null
        return SpeechItem(clip.id, asset.id, clip.sourceStartUs, sourceEndUs, clip.startUs, clip.speed)
    }

    private fun isOwnVoice(uri: String): Boolean =
        OwnedMedia.projectFileName(uri)?.let { name -> OWN_VOICE_PREFIXES.any(name::startsWith) } == true
}
