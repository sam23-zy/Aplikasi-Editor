package com.frameflow.studio.core.autoedit.ai

import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement

/** What Gemini Nano saw in one picture, and how good a moment it is, 0 to 10. */
data class PictureNote(val description: String, val score: Int)

/** Reads Gemini Nano's note on one picture: `{"d": "<description>", "s": <score>}`, leniently. */
object PictureNotes {
    const val MAX_WORDS = 12

    /** The note in [text], or null without both a description and a score. */
    fun read(text: String): PictureNote? {
        for (candidate in Lenient.objects(text)) {
            val fields = Lenient.fields(candidate)
            val description = Lenient.text(fields["d"] ?: fields["description"])
                ?.split(Regex("\\s+"))
                ?.filter { it.isNotEmpty() }
                ?.take(MAX_WORDS)
                ?.joinToString(" ")
            val score = score(fields["s"] ?: fields["score"])
            if (!description.isNullOrEmpty() && score != null) return PictureNote(description, score)
        }
        return null
    }

    /** 7, "7" or "7/10", rounded and clamped to 0–10. */
    private fun score(element: JsonElement?): Int? = Lenient.number(element)?.roundToInt()?.coerceIn(0, 10)
}
