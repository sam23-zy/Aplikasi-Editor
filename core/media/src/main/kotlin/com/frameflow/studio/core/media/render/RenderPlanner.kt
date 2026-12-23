package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.lanesInScreenOrder
import kotlin.math.roundToLong

/** Works out what a project renders; see [RenderPlan]. Pure, so preview and export always agree. */
object RenderPlanner {

    /**
     * The plan of [document]. Media in [offlineAssetIds], or missing, leaves gaps of its length;
     * items in [excludedIds] (a text being edited live) are left out. Only content counts: the
     * selection, playhead, zoom and name never change the plan.
     */
    fun plan(document: ProjectDocument, offlineAssetIds: Set<String>, excludedIds: Set<String> = emptySet()): RenderPlan {
        val lengthUs = document.durationUs
        val usable = { assetId: String -> document.asset(assetId)?.takeUnless { it.id in offlineAssetIds } }
        val tracks = document.timeline.tracks
        val main = document.timeline.mainTrack
        val layers = if (main == null || lengthUs <= 0) {
            emptyList()
        } else {
            overlayLayers(document, usable, lengthUs, excludedIds) + videoLayers(main, usable, lengthUs)
        }
        val audio = tracks.filter { it.kind == TrackKind.AUDIO && !it.muted }.mapNotNull { audioLane(it, usable, lengthUs) }
        val textTracks = tracks.filter { it.kind == TrackKind.TEXT } + tracks.filter { it.kind == TrackKind.CAPTIONS }
        val texts = textTracks.filterNot { it.hidden }.mapNotNull { textLane(it, lengthUs, excludedIds) }
        return RenderPlan(lengthUs, layers, audio, texts)
    }

    /**
     * Each main clip plays on the main layer after its transition in; during that transition its
     * head plays on the transition layer above, over the tail of the clip before.
     */
    private fun videoLayers(main: Track, usable: (String) -> MediaAsset?, lengthUs: Long): List<VideoLayer> {
        val clips = main.clips.sortedBy { it.startUs }
        val bodies = ArrayList<Piece>(clips.size)
        val heads = ArrayList<Piece>()
        clips.forEachIndexed { index, clip ->
            val into = clip.transitionIn?.takeIf { index > 0 }?.let { TransitionWindow(it.kind, clip.startUs, it.durationUs, incoming = true) }
            val outOf = clips.getOrNull(index + 1)?.let { next ->
                next.transitionIn?.let { TransitionWindow(it.kind, next.startUs, it.durationUs, incoming = false) }
            }
            val bodyStartUs = clip.startUs + (into?.durationUs ?: 0L)
            val asset = usable(clip.assetId)
            if (asset == null) {
                bodies += GapPiece(bodyStartUs, clip.endUs - bodyStartUs)
                return@forEachIndexed
            }
            bodies += piece(clip, asset, bodyStartUs, clip.endUs, clip.endUs, outOf, main.muted)
            if (into != null) heads += piece(clip, asset, clip.startUs, bodyStartUs, clip.endUs, into, main.muted)
        }
        return listOf(VideoLayer(LayerRole.TRANSITION, heads), VideoLayer(LayerRole.MAIN, bodies))
            .filter { layer -> layer.pieces.any { it is MediaPiece } }
            .map { it.copy(pieces = padded(it.pieces, lengthUs)) }
    }

    /**
     * One layer for each overlay track that is not hidden, the top one first, holding its clips
     * before the end (the one crossing it cut there) with their sound; a track with nothing to
     * show is no layer. Clips in [excludedIds] (an overlay being moved on the preview) are left out.
     */
    private fun overlayLayers(document: ProjectDocument, usable: (String) -> MediaAsset?, lengthUs: Long, excludedIds: Set<String>): List<VideoLayer> =
        document.timeline.lanesInScreenOrder()
            .filter { it.kind == TrackKind.OVERLAY && !it.hidden }
            .mapNotNull { track ->
                val pieces = track.clips.sortedBy { it.startUs }
                    .filter { it.id !in excludedIds && it.startUs < lengthUs }
                    .mapNotNull { clip ->
                        val asset = usable(clip.assetId)?.takeIf { it.isVisual } ?: return@mapNotNull null
                        val endUs = minOf(clip.endUs, lengthUs)
                        piece(clip, asset, clip.startUs, endUs, endUs, motion = null, muted = false)
                    }
                if (pieces.isEmpty()) null else VideoLayer(LayerRole.OVERLAY, padded(pieces, lengthUs), track.id)
            }

    /** A sound lane's clips before the end, the one crossing it cut there; null when nothing on it is heard. */
    private fun audioLane(track: Track, usable: (String) -> MediaAsset?, lengthUs: Long): AudioLane? {
        val pieces = track.clips.sortedBy { it.startUs }.filter { it.startUs < lengthUs }.mapNotNull { clip ->
            val asset = usable(clip.assetId) ?: return@mapNotNull null
            val endUs = minOf(clip.endUs, lengthUs)
            piece(clip, asset, clip.startUs, endUs, endUs, motion = null, muted = false)
        }
        if (pieces.none { it.audible }) return null
        return AudioLane(track.id, padded(pieces, lengthUs))
    }

    private fun textLane(track: Track, lengthUs: Long, excludedIds: Set<String>): TextLane? {
        val items = track.texts.sortedBy { it.startUs }
            .filter { it.id !in excludedIds && it.startUs < lengthUs }
            .map { if (it.endUs > lengthUs) it.copy(durationUs = lengthUs - it.startUs) else it }
        if (items.isEmpty()) return null
        val captions = if (track.kind == TrackKind.CAPTIONS) track.captionStyle ?: CaptionStyle() else null
        return TextLane(track.id, items, captions)
    }

    /**
     * [clip] from [fromUs] until [toUs] of timeline. Its fade-in starts at the clip's start, its
     * fade-out ends at [fadeOutEndUs]; each is kept where it touches the piece. A transition adds a
     * crossfade over its window: rising into the clip, falling out of it.
     */
    private fun piece(
        clip: Clip,
        asset: MediaAsset,
        fromUs: Long,
        toUs: Long,
        fadeOutEndUs: Long,
        motion: TransitionWindow?,
        muted: Boolean,
    ): MediaPiece {
        val (sourceStartUs, sourceEndUs) = if (asset.kind == MediaKind.IMAGE) {
            0L to toUs - fromUs
        } else {
            fun sourceAt(timeUs: Long) = (clip.sourceStartUs + ((timeUs - clip.startUs) * clip.speed.toDouble()).roundToLong()).coerceAtMost(clip.sourceEndUs)
            sourceAt(fromUs) to if (toUs >= clip.endUs) clip.sourceEndUs else sourceAt(toUs)
        }
        val ramps = buildList {
            if (clip.fadeInUs > 0 && clip.startUs < toUs && clip.startUs + clip.fadeInUs > fromUs) {
                add(GainRamp(clip.startUs - fromUs, clip.fadeInUs, rising = true))
            }
            val fadeOutStartUs = fadeOutEndUs - clip.fadeOutUs
            if (clip.fadeOutUs > 0 && fadeOutStartUs < toUs && fadeOutEndUs > fromUs) {
                add(GainRamp(fadeOutStartUs - fromUs, clip.fadeOutUs, rising = false))
            }
            if (motion != null) add(GainRamp(motion.startUs - fromUs, motion.durationUs, rising = motion.incoming))
        }
        val hasSound = asset.kind == MediaKind.AUDIO || asset.kind == MediaKind.VIDEO && asset.hasAudio
        return MediaPiece(
            startUs = fromUs,
            durationUs = toUs - fromUs,
            clip = clip,
            asset = asset,
            sourceStartUs = sourceStartUs,
            sourceEndUs = sourceEndUs,
            motion = motion,
            gain = ramps,
            audible = hasSound && clip.volume > 0f && !muted,
        )
    }

    /** [pieces] in order with gaps between them and after them until [lengthUs]; neighbouring gaps become one. */
    private fun padded(pieces: List<Piece>, lengthUs: Long): List<Piece> {
        val out = ArrayList<Piece>(pieces.size * 2 + 1)
        fun gap(fromUs: Long, toUs: Long) {
            if (toUs <= fromUs) return
            val last = out.lastOrNull()
            if (last is GapPiece) out[out.lastIndex] = GapPiece(last.startUs, toUs - last.startUs) else out += GapPiece(fromUs, toUs - fromUs)
        }
        var cursorUs = 0L
        for (piece in pieces.sortedBy { it.startUs }) {
            gap(cursorUs, piece.startUs)
            if (piece is GapPiece) gap(piece.startUs, piece.endUs) else out += piece
            cursorUs = maxOf(cursorUs, piece.endUs)
        }
        gap(cursorUs, lengthUs)
        return out
    }
}
