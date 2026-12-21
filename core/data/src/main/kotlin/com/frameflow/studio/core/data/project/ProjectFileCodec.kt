package com.frameflow.studio.core.data.project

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
        return try {
            ProjectJson.decode(document.toString())
        } catch (error: Exception) {
            throw InvalidProjectFileException(error)
        }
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
