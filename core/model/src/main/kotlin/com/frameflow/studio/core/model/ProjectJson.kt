package com.frameflow.studio.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** JSON encoding of [ProjectDocument], tolerant of fields added by newer versions. */
object ProjectJson {
    val format: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    /**
     * Upgrades older documents, keyed by the version they upgrade *from*.
     * Empty while the format is at version 1.
     */
    private val migrations: Map<Int, (JsonObject) -> JsonObject> = emptyMap()

    fun encode(document: ProjectDocument): String =
        format.encodeToString(ProjectDocument.serializer(), document)

    fun decode(text: String): ProjectDocument {
        var element = format.parseToJsonElement(text).jsonObject
        var version = element["schemaVersion"]?.jsonPrimitive?.int ?: 1
        while (version < ProjectDocument.CURRENT_SCHEMA_VERSION) {
            val migrate = migrations[version] ?: break
            element = migrate(element)
            version++
        }
        return format.decodeFromJsonElement(ProjectDocument.serializer(), element)
    }
}
