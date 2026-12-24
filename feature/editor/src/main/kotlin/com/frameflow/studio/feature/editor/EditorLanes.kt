package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimRange
import com.frameflow.studio.core.model.lanesInScreenOrder
import com.frameflow.studio.core.model.trimRanges

/** A lane of the timeline: one track with its items as they are drawn. */
data class LaneUi(
    val trackId: String,
    val kind: TrackKind,
    /** Muted (the main and sound lanes) or hidden (the others). */
    val off: Boolean,
    val items: List<LaneItemUi>,
)

/** An item on a lane: a clip with its media, or a title or caption cue. */
data class LaneItemUi(
    val id: String,
    val trackId: String,
    val startUs: Long,
    val durationUs: Long,
    /** A clip's file name without its extension, or a text's words. */
    val label: String,
    val clip: Clip?,
    val asset: MediaAsset?,
    val text: TextClip?,
    /** Its media can no longer be opened. */
    val offline: Boolean,
    /** How far its edges may be trimmed. */
    val trim: TrimRange,
    /** Where its media's pictures are read, as [ClipUi.uri]; null for a title or caption. */
    val uri: String? = asset?.uri,
) {
    val endUs: Long get() = startUs + durationUs

    /** This clip as the panels edit it; null for a title or caption. */
    fun toClipUi(): ClipUi? {
        val clip = clip ?: return null
        val asset = asset ?: return null
        return ClipUi(clip, asset, offline, uri ?: asset.uri)
    }
}

/** What is selected on the timeline, with what it is. */
sealed interface Selection {
    data class MainClip(val clip: ClipUi) : Selection

    /** A clip on a lane of [kind]: a sound lane or an overlay lane. */
    data class LaneClip(val item: LaneItemUi, val kind: TrackKind) : Selection

    data class Text(val item: LaneItemUi) : Selection

    data class Caption(val item: LaneItemUi) : Selection
}

/** Whether a lane of [kind] is off when muted (sound) rather than when hidden (pictures and words). */
internal fun TrackKind.isSound(): Boolean = this == TrackKind.MAIN || this == TrackKind.AUDIO

/**
 * Every lane of [document] in screen order, the main track included; clips whose media is missing
 * from the project are left out, as the main track's [ClipUi]s leave them out. [offline] lists the
 * assets that cannot be opened; [uriOf] says where an asset's pictures are read.
 */
internal fun lanesOf(document: ProjectDocument, offline: Set<String>, uriOf: (MediaAsset) -> String = MediaAsset::uri): List<LaneUi> {
    val assets = document.assets.associateBy { it.id }
    return document.timeline.lanesInScreenOrder().map { track ->
        val trims = document.trimRanges(track)
        val items = if (track.kind == TrackKind.TEXT || track.kind == TrackKind.CAPTIONS) {
            track.texts.map { text ->
                LaneItemUi(
                    id = text.id,
                    trackId = track.id,
                    startUs = text.startUs,
                    durationUs = text.durationUs,
                    label = text.text,
                    clip = null,
                    asset = null,
                    text = text,
                    offline = false,
                    trim = trims[text.id] ?: TrimRange(text.startUs, text.endUs),
                )
            }
        } else {
            track.clips.mapNotNull { clip ->
                val asset = assets[clip.assetId] ?: return@mapNotNull null
                LaneItemUi(
                    id = clip.id,
                    trackId = track.id,
                    startUs = clip.startUs,
                    durationUs = clip.durationUs,
                    label = asset.title,
                    clip = clip,
                    asset = asset,
                    text = null,
                    offline = asset.id in offline,
                    trim = trims[clip.id] ?: TrimRange(clip.startUs, clip.endUs),
                    uri = uriOf(asset),
                )
            }
        }
        LaneUi(track.id, track.kind, off = if (track.kind.isSound()) track.muted else track.hidden, items = items)
    }
}

/**
 * The lanes worked out for one timeline and media list, with what was known then of which media
 * can be opened ([readable], by URI); their items by id.
 */
internal class Lanes(
    val lanes: List<LaneUi>,
    private val timeline: Timeline,
    private val assets: List<MediaAsset>,
    private val readable: Map<String, Boolean>,
) {
    private val byId: Map<String, Pair<TrackKind, LaneItemUi>> by lazy {
        HashMap<String, Pair<TrackKind, LaneItemUi>>().apply {
            for (lane in lanes) for (item in lane.items) put(item.id, lane.kind to item)
        }
    }

    /** Whether these are the lanes of [document] as [readable] says: the same timeline, media and checks, not just equal ones. */
    fun areOf(document: ProjectDocument, readable: Map<String, Boolean>): Boolean =
        document.timeline === timeline && document.assets === assets && readable === this.readable

    /** What selecting [itemId] means; [clips] are the main track's clips. Null when no item has that id. */
    fun selectionOf(itemId: String?, clips: List<ClipUi>): Selection? {
        val (kind, item) = byId[itemId ?: return null] ?: return null
        return when (kind) {
            TrackKind.MAIN -> clips.firstOrNull { it.id == itemId }?.let(Selection::MainClip)
            TrackKind.OVERLAY, TrackKind.AUDIO -> Selection.LaneClip(item, kind)
            TrackKind.TEXT -> Selection.Text(item)
            TrackKind.CAPTIONS -> Selection.Caption(item)
        }
    }

    companion object {
        /** The lanes of [document], [offline] being the media [readable] says cannot be opened. */
        fun of(document: ProjectDocument, offline: Set<String>, readable: Map<String, Boolean>, uriOf: (MediaAsset) -> String): Lanes =
            Lanes(lanesOf(document, offline, uriOf), document.timeline, document.assets, readable)
    }
}

/** The name a clip of this media goes by on the timeline: its file name without the extension. */
internal val MediaAsset.title: String
    get() = displayName.substringBeforeLast('.').ifEmpty { displayName }
