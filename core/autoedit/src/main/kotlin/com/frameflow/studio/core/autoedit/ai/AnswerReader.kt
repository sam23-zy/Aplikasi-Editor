package com.frameflow.studio.core.autoedit.ai

import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Reads Gemini's JSON answer leniently (design §6.2): what it can't read stays null. */
object AnswerReader {
    /** The answer in [text], or null when it holds no JSON object with a segments array. */
    fun read(text: String): EditAnswer? {
        for (candidate in Lenient.objects(text)) {
            val fields = Lenient.fields(candidate)
            val segments = fields["segments"] as? JsonArray ?: continue
            return EditAnswer(
                summary = Lenient.text(fields["summary"]),
                style = Lenient.text(fields["style"]),
                aspect = Lenient.text(fields["aspect"]),
                look = Lenient.text(fields["look"]),
                music = Lenient.text(fields["music"]),
                title = Lenient.text(fields["title"]),
                segments = segments.mapNotNull { (it as? JsonObject)?.let(::segment) },
            )
        }
        return null
    }

    private fun segment(item: JsonObject): AnswerSegment {
        val fields = Lenient.fields(item)
        return AnswerSegment(
            clip = Lenient.integer(fields["clip"]),
            startS = Lenient.number(fields["start"]),
            endS = Lenient.number(fields["end"]),
            seconds = Lenient.number(fields["seconds"]),
            speed = Lenient.text(fields["speed"])?.let(Lenient::speed),
            transition = Lenient.text(fields["transition"]),
            sound = Lenient.flag(fields["sound"]),
            text = Lenient.text(fields["text"]),
            focusX = Lenient.number(fields["focusx"]),
            focusY = Lenient.number(fields["focusy"]),
            effect = Lenient.text(fields["effect"]),
            motion = Lenient.text(fields["motion"]),
        )
    }
}

/** What the readers share: finding JSON objects in loose text, and reading values written as numbers or as words. */
internal object Lenient {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        allowTrailingComma = true
        allowComments = true
    }

    private val CLOCK = Regex("""(\d+):(\d+(?:[.,]\d+)?)\s*(?:s|sec|secs|seconds?)?""")
    private val NUMBER = Regex("""[-+]?(?:\d+(?:[.,]\d+)?|[.,]\d+)""")
    private val DIGITS = Regex("""\d+""")
    private val TRUE = setOf("true", "yes", "y", "on", "keep")
    private val FALSE = setOf("false", "no", "n", "off", "mute", "none")

    /**
     * Every JSON object in [text] that parses, in order: from each `{` to its matching `}`, so
     * fences and words around the JSON are skipped.
     */
    fun objects(text: String): Sequence<JsonObject> = sequence {
        var from = text.indexOf('{')
        while (from >= 0) {
            val end = matchingBrace(text, from)
            if (end > from) {
                val element = runCatching { json.parseToJsonElement(text.substring(from, end + 1)) }.getOrNull()
                if (element is JsonObject) yield(element)
            }
            from = text.indexOf('{', from + 1)
        }
    }

    /** [item]'s values by a key that ignores case and anything but letters and digits: "focus_x" and "focusX" are one. */
    fun fields(item: JsonObject): Map<String, JsonElement> =
        item.entries.associate { (key, value) -> key.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() } to value }

    /** A string or number's text; null for null, objects and arrays. */
    fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

    fun number(element: JsonElement?): Double? = text(element)?.let(::number)

    /** A number written loosely: "1.5", "4s", "3,5", "0:12.5" (minutes and seconds), else the first number in the text. */
    fun number(text: String): Double? {
        val plain = text.trim().lowercase(Locale.ROOT)
        plain.toDoubleOrNull()?.let { return it.takeIf(Double::isFinite) }
        CLOCK.matchEntire(plain)?.let { return finite(it.groupValues[1].toDouble() * 60 + decimal(it.groupValues[2])) }
        return NUMBER.find(plain)?.let { finite(decimal(it.value)) }
    }

    /** A whole number: 3, 3.0, "3" or "clip 3". */
    fun integer(element: JsonElement?): Int? {
        val text = text(element) ?: return null
        text.trim().toDoubleOrNull()?.let { value ->
            return if (value.isFinite() && value == floor(value) && abs(value) < 1e6) value.toInt() else null
        }
        return DIGITS.find(text)?.value?.toIntOrNull()
    }

    /** true, "true", "yes" or 1; false, "false", "no" or 0. */
    fun flag(element: JsonElement?): Boolean? {
        val text = text(element)?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when {
            text in TRUE -> true
            text in FALSE -> false
            else -> text.toDoubleOrNull()?.takeIf(Double::isFinite)?.let { it != 0.0 }
        }
    }

    /** A speed written 0.5, "0.5", "0.5x", "x0.5" or "x0,5", as its plain number text ("0.5", "1", "2"). */
    fun speed(text: String): String? {
        val bare = text.trim().lowercase(Locale.ROOT).replace('×', 'x').removePrefix("x").removeSuffix("x").trim()
        val value = number(bare) ?: return null
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }

    private fun decimal(text: String): Double = text.replace(',', '.').toDouble()

    private fun finite(value: Double): Double? = value.takeIf(Double::isFinite)

    /** The index of the `}` that closes the `{` at [from], skipping strings; -1 when it never closes. */
    private fun matchingBrace(text: String, from: Int): Int {
        var depth = 0
        var inString = false
        var i = from
        while (i < text.length) {
            val char = text[i]
            if (inString) {
                if (char == '\\') i++ else if (char == '"') inString = false
            } else {
                when (char) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> if (--depth == 0) return i
                }
            }
            i++
        }
        return -1
    }
}
