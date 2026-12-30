package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.Request

/**
 * One model the Gemini key may use, as the model list gives it: [name] is "models/<id>",
 * [methods] its supported generation methods, and [outputTokenLimit] the most it may write, when
 * the list says.
 */
data class ListedModel(val name: String, val displayName: String, val methods: List<String>, val outputTokenLimit: Int?)

/** Gemini's model list, which Veo and Auto Edit both read. Never counted. */
internal object GeminiModelList {
    const val MAX_PAGES = 5
    private const val PAGE_SIZE = "1000"

    /**
     * Up to [MAX_PAGES] pages of 1,000 models, joined by nextPageToken, for [use]: Veo asks under
     * its consent ([CloudUse.GENERAL]), Auto Edit with the key alone ([CloudUse.MODEL_LIST]).
     * Names that are not plain "models/<id>" are dropped. Any page that fails fails the list.
     */
    suspend fun read(http: CloudHttp, use: CloudUse): CloudOutcome<List<ListedModel>> {
        val found = mutableListOf<ListedModel>()
        var pageToken: String? = null
        for (page in 1..MAX_PAGES) {
            val url = http.url(AiProviderId.GEMINI, GeminiVideoClient.MODELS).newBuilder()
                .addQueryParameter("pageSize", PAGE_SIZE)
                .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                .build()
            val reply = http.send(AiProviderId.GEMINI, counts = false, use = use) { key ->
                Request.Builder().url(url).keyed(AiProviderId.GEMINI, key).get().build()
            }
            val root = when (reply) {
                is CloudReply.Failed -> return CloudOutcome.Failed(reply.error)
                is CloudReply.Ok -> jsonObject(reply.text()) ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            }
            (root["models"] as? JsonArray).orEmpty().forEach { element ->
                val model = element as? JsonObject ?: return@forEach
                val name = model["name"].string()?.takeIf(GeminiVideoClient::isModelName) ?: return@forEach
                found += ListedModel(
                    name = name,
                    displayName = model["displayName"].string()?.takeIf { it.isNotBlank() } ?: name.removePrefix("models/"),
                    methods = (model["supportedGenerationMethods"] as? JsonArray).orEmpty().mapNotNull { it.string() },
                    outputTokenLimit = (model["outputTokenLimit"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it > 0 },
                )
            }
            pageToken = root["nextPageToken"].string()?.takeIf { it.isNotEmpty() } ?: break
        }
        return CloudOutcome.Ok(found)
    }

    private fun jsonObject(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
}
