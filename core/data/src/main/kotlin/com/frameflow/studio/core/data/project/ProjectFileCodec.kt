package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.model.MAX_SPEED
import com.frameflow.studio.core.model.MAX_VOLUME
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.MIN_SPEED
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class InvalidProjectFileException(cause: Throwable? = null) : Exception("Not a FRAMEFLOW project file", cause)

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
            throw InvalidProjectFileException(error)
        }
        if (root["format"]?.jsonPrimitive?.contentOrNull != FORMAT) throw InvalidProjectFileException()
        val document = root["document"] ?: throw InvalidProjectFileException()
        val decoded = try {
            ProjectJson.decode(document.toString())
        } catch (error: Exception) {
            throw InvalidProjectFileException(error)
        }
        if (!decoded.canBeOpened()) throw InvalidProjectFileException()
        return decoded
    }

    /**
     * Whether the editor can open [this]. The app never writes anything else, but a damaged or
     * hand-edited file can hold values that the player and the clip strip reject by crashing.
     */
    private fun ProjectDocument.canBeOpened(): Boolean {
        val assetIds = assets.mapTo(HashSet()) { it.id }
        val clips = timeline.clips
        return canvas.frameRate in 1..MAX_FRAME_RATE &&
            assetIds.size == assets.size &&
            clips.distinctBy { it.id }.size == clips.size &&
            assets.none { it.kind == MediaKind.VIDEO && it.durationUs <= 0 } &&
            clips.all { clip ->
                clip.assetId in assetIds &&
                    clip.startUs in 0..MAX_TIME_US &&
                    clip.sourceStartUs >= 0 &&
                    clip.durationUs in MIN_CLIP_US..MAX_TIME_US &&
                    clip.speed in MIN_SPEED..MAX_SPEED &&
                    clip.volume in 0f..MAX_VOLUME &&
                    clip.transform.isValid &&
                    clip.grade.isValid
            } &&
            photoCanBeOpened()
    }

    /** The photo's turn, crop and colour are valid, and every layer shows one of the project's images. */
    private fun ProjectDocument.photoCanBeOpened(): Boolean {
        val images = assets.filter { it.kind == MediaKind.IMAGE }.mapTo(HashSet()) { it.id }
        val layers = photo.layers
        return photo.transform.isValid &&
            photo.grade.isValid &&
            layers.size <= ImageLayer.MAX_LAYERS &&
            layers.distinctBy { it.id }.size == layers.size &&
            layers.all { it.isValid && it.assetId in images }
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
