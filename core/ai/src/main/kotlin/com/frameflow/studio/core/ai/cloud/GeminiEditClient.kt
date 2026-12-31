package com.frameflow.studio.core.ai.cloud

import android.util.Log
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.Prompt
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Request

/**
 * Google's Gemini API for AI Auto Edit, with the person's own key: the models the key may use,
 * and one request that sends the pictures and sound with the prompt and gives back the answer's
 * text. Only the request itself is counted, as soon as all of it has gone, because Google counts
 * it from then whether or not its answer comes back; it asks for Auto Edit's own consent.
 */
@Singleton
class GeminiEditClient @Inject constructor(private val http: CloudHttp) {
    /** The key's models, never counted and asking no consent (P10). */
    suspend fun models(): CloudOutcome<List<ListedModel>> = GeminiModelList.read(http, CloudUse.MODEL_LIST)

    /**
     * One counted generateContent request to [model] with [prompt] and the [files] it names,
     * asking for JSON in the prompt's schema. Gives the answer's text without its thought parts.
     * [onSent] hears (bytes sent, bytes in all) as the request goes out, on OkHttp's thread.
     */
    suspend fun edit(
        model: String,
        prompt: Prompt,
        files: Map<MediaKey, File>,
        temperature: Float,
        seed: Int,
        maxOutputTokens: Int = MAX_OUTPUT_TOKENS,
        onSent: (sent: Long, total: Long) -> Unit,
    ): CloudOutcome<String> {
        if (!GeminiVideoClient.isModelName(model)) return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        val started = System.nanoTime()
        val sentAt = AtomicLong(0L)
        val body = EditRequestBody(prompt, files, temperature, seed, maxOutputTokens) { sent, total ->
            if (sent == total) sentAt.compareAndSet(0L, System.nanoTime())
            onSent(sent, total)
        }
        if (body.contentLength() > MAX_BODY_BYTES) {
            Log.i(TAG, "edit request: ${body.contentLength()} B, over $MAX_BODY_BYTES B, not sent")
            return CloudOutcome.Failed(CloudError.TooLarge)
        }
        val reply = http.send(AiProviderId.GEMINI, counts = true, use = CloudUse.AUTO_EDIT, readTimeoutMillis = READ_TIMEOUT_MS, countWhenSent = true) { key ->
            Request.Builder()
                .url(http.url(AiProviderId.GEMINI, "${GeminiVideoClient.VERSION}/$model:generateContent"))
                .keyed(AiProviderId.GEMINI, key)
                .post(body)
                .build()
        }
        val outcome = when (reply) {
            is CloudReply.Failed -> CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> answer(reply.text())
        }
        val ended = System.nanoTime()
        val sent = sentAt.get()
        Log.i(
            TAG,
            "edit request: ${body.contentLength()} B" +
                (if (sent == 0L) ", not all sent" else ", sent in ${millis(sent - started)} ms, answered in ${millis(ended - sent)} ms") +
                ", " + when (outcome) {
                    is CloudOutcome.Ok -> "answer of ${outcome.value.length} chars"
                    is CloudOutcome.Failed -> "failed: ${outcome.error::class.simpleName}"
                },
        )
        return outcome
    }

    companion object {
        /** Gemini's cap on a request with inline data. */
        const val MAX_BODY_BYTES = 20_000_000L

        /** How long the answer may take: the model looks at every picture and listens first. */
        const val READ_TIMEOUT_MS = 180_000L

        /** Thinking counts against the cap, so it leaves room for both (P3). */
        const val MAX_OUTPUT_TOKENS = 32_768

        private const val TAG = "FfAutoEdit"
        private val FILTERED = setOf("SAFETY", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")

        /**
         * The text of the first candidate, its thought parts skipped. A blocked prompt or a
         * filtered finish is [CloudError.ContentFiltered]; an answer cut short at the token cap,
         * or one with no candidate or no text, is [CloudError.UnexpectedAnswer].
         */
        internal fun answer(text: String): CloudOutcome<String> {
            val root = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (e: IllegalArgumentException) {
                null
            } ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            if ((root["promptFeedback"] as? JsonObject)?.get("blockReason").string() != null) {
                return CloudOutcome.Failed(CloudError.ContentFiltered)
            }
            val candidate = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
                ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            when (candidate["finishReason"].string()) {
                in FILTERED -> return CloudOutcome.Failed(CloudError.ContentFiltered)
                "MAX_TOKENS" -> return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            }
            val parts = ((candidate["content"] as? JsonObject)?.get("parts") as? JsonArray).orEmpty()
            val answer = parts.mapNotNull { element ->
                val part = element as? JsonObject ?: return@mapNotNull null
                if ((part["thought"] as? JsonPrimitive)?.booleanOrNull == true) null else part["text"].string()
            }.joinToString("")
            return if (answer.isBlank()) CloudOutcome.Failed(CloudError.UnexpectedAnswer) else CloudOutcome.Ok(answer)
        }

        private fun millis(nanos: Long): Long = TimeUnit.NANOSECONDS.toMillis(nanos)

        private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
