package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.ceil
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Turns what a provider or the network answered into exactly one [CloudError]. */
object CloudErrors {
    private const val TEXT_MAX_LENGTH = 300

    fun fromHttp(provider: AiProviderId, code: Int, retryAfter: String?, body: String?, nowMillis: Long): CloudError = when {
        code == 401 -> CloudError.KeyRejected
        code == 403 -> if (provider == AiProviderId.STABILITY && body?.contains("content_moderation") == true) {
            CloudError.ContentFiltered
        } else {
            CloudError.KeyRejected
        }
        code == 402 -> CloudError.NoCredits
        code == 413 -> CloudError.TooLarge
        code == 429 -> CloudError.TooManyRequests(retryAfterSeconds(retryAfter, nowMillis))
        // Gemini answers a key it does not know with a 400 that names it.
        code == 400 && provider == AiProviderId.GEMINI && body?.contains("API_KEY_INVALID") == true -> CloudError.KeyRejected
        code == 400 || code == 422 -> providerText(body)?.let { CloudError.ProviderMessage(it) } ?: CloudError.UnexpectedAnswer
        code in 500..599 -> CloudError.ProviderTrouble
        else -> CloudError.UnexpectedAnswer
    }

    /** OkHttp's call timeout is an [InterruptedIOException] whose message is "timeout". */
    fun fromException(e: IOException): CloudError = when {
        e is SocketTimeoutException -> CloudError.TimedOut
        e is InterruptedIOException && e.message == "timeout" -> CloudError.TimedOut
        else -> CloudError.NoInternet
    }

    /** Seconds from a `Retry-After` header: a number, or an HTTP date; never negative. */
    fun retryAfterSeconds(header: String?, nowMillis: Long): Int? {
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        value.toLongOrNull()?.let { return it.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() }
        val at = try {
            ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
        } catch (e: DateTimeParseException) {
            return null
        }
        val seconds = ceil((at.toInstant().toEpochMilli() - nowMillis) / 1000.0)
        return seconds.coerceIn(0.0, Int.MAX_VALUE.toDouble()).toInt()
    }

    /**
     * The provider's own words from an error body: `error.message` (Groq, Gemini), then
     * `errors[0]` or `message` (Stability). Plain, on one line, at most 300 characters.
     */
    fun providerText(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val root = try {
            Json.parseToJsonElement(body)
        } catch (e: SerializationException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        val json = root as? JsonObject ?: return null
        val text = (json["error"] as? JsonObject)?.get("message")?.text()
            ?: (json["errors"] as? JsonArray)?.firstOrNull()?.text()
            ?: json["message"]?.text()
            ?: return null
        return plain(text).takeIf { it.isNotEmpty() }
    }

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun plain(text: String): String {
        val line = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (line.length <= TEXT_MAX_LENGTH) return line
        val end = if (line[TEXT_MAX_LENGTH - 1].isHighSurrogate()) TEXT_MAX_LENGTH - 1 else TEXT_MAX_LENGTH
        return line.substring(0, end)
    }
}
