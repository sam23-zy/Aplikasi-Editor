package com.frameflow.studio.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A template as JSON, tolerant of fields added by newer versions. */
object TemplateCodec {
    private val format = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encode(template: Template): String = format.encodeToString(Template.serializer(), template)

    /** The template in [json]; null for JSON that is broken, from a newer version, or a template that is not valid. */
    fun decode(json: String): Template? {
        val element = runCatching { format.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
        val version = runCatching { element["version"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: Template.VERSION
        if (version > Template.VERSION) return null
        val template = runCatching { format.decodeFromJsonElement(Template.serializer(), element) }.getOrNull()
        return template?.takeIf { it.isValid }
    }
}
