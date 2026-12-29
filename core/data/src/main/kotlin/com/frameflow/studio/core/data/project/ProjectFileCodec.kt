package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.areValidEffects
import com.frameflow.studio.core.model.areValidKeyframes
import com.frameflow.studio.core.model.MAX_FADE_US
import com.frameflow.studio.core.model.MAX_SPEED
import com.frameflow.studio.core.model.MAX_VOLUME
import com.frameflow.studio.core.model.MIN_SPEED
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectJson
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.maxTracks
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A file that cannot be imported. [damaged] when it says it is a FRAMEFLOW project but cannot be
 * read or opened; otherwise it is some other kind of file.
 */
class InvalidProjectFileException(val damaged: Boolean, cause: Throwable? = null) :
    Exception(if (damaged) "A damaged FRAMEFLOW project file" else "Not a FRAMEFLOW project file", cause)

/**
 * The `.ffproj` project file: the project document wrapped with a format
 * marker. Media is referenced, not embedded, so files that are not on the
 * importing device show as offline and can be relinked.
 */
object ProjectFileCodec {
    const val EXTENSION = "ffproj"

    /** A neutral type so document pickers keep the `.ffproj` name as given. */
    const val MIME_TYPE = "application/octet-stream"

    /** Project files larger than this are rejected (documents are a few kilobytes). */
    const val MAX_BYTES = 8 * 1024 * 1024

    private const val FORMAT = "frameflow-project"

    /** How the format reads at the start of a file this app wrote, whatever follows. */
    private val FORMAT_MARKER = Regex("\"format\"\\s*:\\s*\"$FORMAT\"")

    /** How far into a file that cannot be parsed the format is looked for. */
    private const val MARKER_SEARCH_CHARS = 256
    private const val FORMAT_VERSION = 1

    /** The highest frame rate a project file may ask for. */
    private const val MAX_FRAME_RATE = 240

    /** The player cannot show a clip for less than a millisecond. */
    private const val MIN_CLIP_US = 1_000L

    /** No clip may last longer, or start later, than a week, which keeps sums of times far from overflowing. */
    private const val MAX_TIME_US = 7L * 24 * 60 * 60 * 1_000_000
    private val INVALID_CHARS = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    fun encode(document: ProjectDocument, exportedAtMillis: Long): String {
        val root = JsonObject(
            mapOf(
                "format" to JsonPrimitive(FORMAT),
                "formatVersion" to JsonPrimitive(FORMAT_VERSION),
                "exportedAtMillis" to JsonPrimitive(exportedAtMillis),
                "document" to ProjectJson.format.encodeToJsonElement(ProjectDocument.serializer(), document),
            ),
        )
        return ProjectJson.format.encodeToString(JsonObject.serializer(), root)
    }

    fun decode(text: String): ProjectDocument {
        val root = try {
            ProjectJson.format.parseToJsonElement(text).jsonObject
        } catch (error: Exception) {
            // A file cut short or garbled still starts the way this app writes it.
            throw InvalidProjectFileException(damaged = FORMAT_MARKER.containsMatchIn(text.take(MARKER_SEARCH_CHARS)), cause = error)
        }
        if (root["format"]?.jsonPrimitive?.contentOrNull != FORMAT) throw InvalidProjectFileException(damaged = false)
        val document = root["document"] ?: throw InvalidProjectFileException(damaged = true)
        val decoded = try {
            ProjectJson.decode(document.toString())
        } catch (error: Exception) {
            throw InvalidProjectFileException(damaged = true, cause = error)
        }
        if (!decoded.canBeOpened()) throw InvalidProjectFileException(damaged = true)
        val tracks = decoded.timeline.tracks.map { if (it.kind == TrackKind.MAIN) it.packed() else it }
        return decoded.copy(timeline = decoded.timeline.copy(tracks = tracks))
    }

    /**
     * Whether the editor can open [this]. The app never writes anything else, but a damaged or
     * hand-edited file can hold values that the player and the clip strip reject by crashing.
     */
    private fun ProjectDocument.canBeOpened(): Boolean {
        val assetsById = assets.associateBy { it.id }
        val clips = timeline.clips
        val itemIds = clips.map { it.id } + timeline.texts.map { it.id }
        return canvas.frameRate in 1..MAX_FRAME_RATE &&
            assetsById.size == assets.size &&
            itemIds.toSet().size == itemIds.size &&
            assets.none { it.kind == MediaKind.VIDEO && it.durationUs <= 0 } &&
            assets.all { it.uriIsWellFormed() } &&
            clips.all { clip ->
                clip.assetId in assetsById &&
                    clip.startUs in 0..MAX_TIME_US &&
                    clip.sourceStartUs >= 0 &&
                    clip.durationUs in MIN_CLIP_US..MAX_TIME_US &&
                    clip.speed in MIN_SPEED..MAX_SPEED &&
                    clip.volume in 0f..MAX_VOLUME &&
                    clip.transform.isValid &&
                    clip.grade.isValid &&
                    clip.fadeInUs in 0..MAX_FADE_US &&
                    clip.fadeOutUs in 0..MAX_FADE_US &&
                    clip.fadeInUs + clip.fadeOutUs <= clip.durationUs &&
                    clip.transitionIn?.isValid != false &&
                    clip.placement.isValid &&
                    clip.keyframes.areValidKeyframes &&
                    clip.effects.areValidEffects(forPhoto = false) &&
                    clip.chromaKey?.isValid != false &&
                    clip.mask?.isValid != false &&
                    clip.reversedFrom?.let { it.assetId in assetsById && it.sourceStartUs in 0 until it.sourceEndUs } != false
            } &&
            tracksCanBeOpened(assetsById) &&
            photoCanBeOpened()
    }

    /**
     * Media the app owns stays inside its project's folder, a built-in sound or track is sound, and
     * a picture the app draws is a picture it can draw.
     */
    private fun MediaAsset.uriIsWellFormed(): Boolean = when {
        uri.startsWith(OwnedMedia.PROJECT) -> OwnedMedia.projectFileName(uri) != null
        uri.startsWith(OwnedMedia.SOUND) -> OwnedMedia.soundId(uri) != null && kind == MediaKind.AUDIO
        uri.startsWith(OwnedMedia.MUSIC) -> OwnedMedia.musicId(uri) != null && kind == MediaKind.AUDIO
        uri.startsWith(OwnedMedia.STICKER) -> OwnedMedia.stickerId(uri) != null && kind == MediaKind.IMAGE
        uri.startsWith(OwnedMedia.SHAPE) -> OwnedMedia.shapeSpec(uri) != null && kind == MediaKind.IMAGE
        uri.startsWith(OwnedMedia.BACKGROUND) -> OwnedMedia.background(uri) != null && kind == MediaKind.IMAGE
        uri.startsWith(OwnedMedia.FRAME) -> OwnedMedia.frame(uri) != null && kind == MediaKind.IMAGE
        else -> true
    }

    /** Track ids are distinct, each kind stays within its limit and every track holds only its own items. */
    private fun ProjectDocument.tracksCanBeOpened(assets: Map<String, MediaAsset>): Boolean {
        val tracks = timeline.tracks
        return tracks.map { it.id }.toSet().size == tracks.size &&
            TrackKind.entries.all { kind -> tracks.count { it.kind == kind } <= kind.maxTracks } &&
            tracks.all { it.canBeOpened(assets) }
    }

    private fun Track.canBeOpened(assets: Map<String, MediaAsset>): Boolean {
        val holdsClips = kind == TrackKind.MAIN || kind == TrackKind.OVERLAY || kind == TrackKind.AUDIO
        val holdsOwnItems = if (holdsClips) texts.isEmpty() else clips.isEmpty()
        val styleFits = captionStyle?.let { kind == TrackKind.CAPTIONS && it.isValid } ?: true
        val transitionsFit = kind == TrackKind.MAIN || clips.none { it.transitionIn != null }
        val mediaFits = clips.all { clip ->
            val asset = assets[clip.assetId]
            when {
                asset == null -> false
                kind == TrackKind.AUDIO -> asset.kind == MediaKind.AUDIO || asset.kind == MediaKind.VIDEO && asset.hasAudio
                else -> asset.isVisual
            }
        }
        val textsFit = texts.all { it.startUs in 0..MAX_TIME_US && it.isValidFor(kind) }
        // Keys and masks cut out overlays only; a sound has no picture to place, move or change.
        val looksFit = clips.all { clip ->
            (kind == TrackKind.OVERLAY || clip.chromaKey == null && clip.mask == null) &&
                (kind != TrackKind.AUDIO || clip.keyframes.isEmpty() && clip.effects.isEmpty() && clip.placement == LayerPlacement())
        }
        // The main track is packed on import; on every other track items are in order and apart.
        val spans = if (kind == TrackKind.MAIN) emptyList() else clips.map { it.startUs to it.endUs } + texts.map { it.startUs to it.endUs }
        val inOrderAndApart = spans.zipWithNext().all { (before, after) -> before.second <= after.first }
        return holdsOwnItems && styleFits && transitionsFit && mediaFits && textsFit && looksFit && inOrderAndApart
    }

    /**
     * The photo's turn, crop and colour are valid, every layer shows one of the project's images,
     * texts, border, effects and perspective are in range, and layers and texts have distinct ids.
     * A cut-out uses one of the project's cut-out masks and, behind it, one of its images; a retouch
     * holds up to ten faces in range.
     */
    private fun ProjectDocument.photoCanBeOpened(): Boolean {
        val images = assets.filter { it.kind == MediaKind.IMAGE }.mapTo(HashSet()) { it.id }
        val layers = photo.layers
        val texts = photo.texts
        val ids = layers.map { it.id } + texts.map { it.id }
        return photo.transform.isValid &&
            photo.grade.isValid &&
            layers.size <= ImageLayer.MAX_LAYERS &&
            layers.all { it.isValid && it.assetId in images } &&
            texts.size <= PhotoText.MAX_TEXTS &&
            texts.all { it.isValid } &&
            ids.toSet().size == ids.size &&
            photo.border?.isValid != false &&
            photo.effects.areValidEffects(forPhoto = true) &&
            photo.perspective.isValid &&
            photo.cutout?.let { it.isValid && (it.backgroundPhotoId?.let(images::contains) ?: true) } != false &&
            photo.retouch?.isValid != false
    }

    /** A safe file name for [projectName]: characters file systems reject become `_`. */
    fun fileNameFor(projectName: String): String {
        val cleaned = projectName
            .map { char -> if (char in INVALID_CHARS || char.isISOControl()) '_' else char }
            .joinToString("")
            .trim()
            .take(80)
        val base = if (cleaned.isBlank() || cleaned.all { it == '_' || it == '.' }) "project" else cleaned
        return "$base.$EXTENSION"
    }
}
