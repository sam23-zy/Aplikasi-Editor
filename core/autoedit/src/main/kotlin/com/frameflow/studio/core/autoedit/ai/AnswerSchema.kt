package com.frameflow.studio.core.autoedit.ai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The JSON schema Gemini answers in (design §6.2), sent as `responseJsonSchema`. */
object AnswerSchema {
    const val TITLE_MAX = 40
    const val TEXT_MAX = 40
    const val MAX_SEGMENTS = 80

    val MOTIONS = listOf("none", "zoom_in", "zoom_out")

    private val SCHEMA: JsonObject by lazy { build() }

    fun schema(): JsonObject = SCHEMA

    private fun build(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            text("summary", "One sentence for the person about the edit you made.")
            choice("style", BuildingBlocks.STYLES.keys, "The style that fits the edit; it sets the title's look.")
            choice("aspect", BuildingBlocks.ASPECTS.keys, "The edit's shape, used only when the person left it to you.")
            choice("look", BuildingBlocks.LOOKS + "none", "The colour look for the whole edit.")
            choice("music", BuildingBlocks.TRACKS.keys + "none", "The music, used only when the person left it to you.")
            text("title", "Shown at the start; may be empty.", maxLength = TITLE_MAX)
            putJsonObject("segments") {
                put("type", "array")
                put("description", "The edit's moments, in play order.")
                put("minItems", 1)
                put("maxItems", MAX_SEGMENTS)
                putJsonObject("items") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("clip") {
                            put("type", "integer")
                            put("description", "The clip's number.")
                        }
                        number("start", "A video's start, in seconds within the clip.")
                        number("end", "A video's end, in seconds within the clip.")
                        number("seconds", "A photo's time on screen, in seconds.")
                        choice("speed", BuildingBlocks.SPEEDS.keys, "How fast the footage plays; 1 is normal.")
                        choice("transition", listOf("cut") + BuildingBlocks.TRANSITIONS.keys, "How the segment begins.")
                        putJsonObject("sound") {
                            put("type", "boolean")
                            put("description", "Keep the clip's own sound.")
                        }
                        text("text", "Optional words on screen during the segment.", maxLength = TEXT_MAX)
                        fraction("focus_x", "Across the upright picture, 0 to 1: what must stay in frame.")
                        fraction("focus_y", "Down the upright picture, 0 to 1: what must stay in frame.")
                        choice("effect", BuildingBlocks.EFFECTS.keys + "none", "An effect for the segment.")
                        choice("motion", MOTIONS, "A slow zoom, for photos.")
                    }
                    putJsonArray("required") { add("clip") }
                }
            }
        }
        putJsonArray("required") {
            add("summary")
            add("segments")
        }
    }

    private fun JsonObjectBuilder.text(name: String, description: String, maxLength: Int? = null) = putJsonObject(name) {
        put("type", "string")
        put("description", description)
        if (maxLength != null) put("maxLength", maxLength)
    }

    private fun JsonObjectBuilder.choice(name: String, ids: Collection<String>, description: String) = putJsonObject(name) {
        put("type", "string")
        put("description", description)
        putJsonArray("enum") { ids.forEach { add(it) } }
    }

    private fun JsonObjectBuilder.number(name: String, description: String) = putJsonObject(name) {
        put("type", "number")
        put("description", description)
        put("minimum", 0)
    }

    private fun JsonObjectBuilder.fraction(name: String, description: String) = putJsonObject(name) {
        put("type", "number")
        put("description", description)
        put("minimum", 0)
        put("maximum", 1)
    }
}
