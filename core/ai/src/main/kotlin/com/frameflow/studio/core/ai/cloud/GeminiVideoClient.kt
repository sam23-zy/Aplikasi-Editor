package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.VideoAspect
import java.io.File
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Where a Veo operation stands. */
sealed interface VeoCheck {
    data object Running : VeoCheck

    /** Finished: the video waits at [videoUri]. */
    data class Done(val videoUri: String) : VeoCheck

    /** Finished, but the provider withheld the video for its content rules. */
    data object Filtered : VeoCheck

    /** Finished without a video; [message] is the provider's words, or empty. */
    data class Failed(val message: String) : VeoCheck
}

/**
 * Google's Gemini API, for Veo only, with the person's own key: the models that make videos, a
 * long-running request, its checks and the download. Only the request itself is counted.
 */
@Singleton
class GeminiVideoClient @Inject constructor(private val http: CloudHttp) {
    /** The Veo models that run long, from at most [MAX_PAGES] pages of the list. Not counted. */
    suspend fun models(): CloudOutcome<List<VeoModel>> {
        val found = mutableListOf<VeoModel>()
        var pageToken: String? = null
        for (page in 1..MAX_PAGES) {
            val url = http.url(AiProviderId.GEMINI, MODELS).newBuilder()
                .addQueryParameter("pageSize", PAGE_SIZE)
                .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                .build()
            val reply = http.send(AiProviderId.GEMINI, counts = false) { key ->
                Request.Builder().url(url).keyed(AiProviderId.GEMINI, key).get().build()
            }
            val root = when (reply) {
                is CloudReply.Failed -> return CloudOutcome.Failed(reply.error)
                is CloudReply.Ok -> jsonObject(reply.text()) ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            }
            (root["models"] as? JsonArray).orEmpty().forEach { element ->
                val model = element as? JsonObject ?: return@forEach
                val name = model["name"].string() ?: return@forEach
                val methods = (model["supportedGenerationMethods"] as? JsonArray).orEmpty().mapNotNull { it.string() }
                if (VEO in name.lowercase() && LONG_RUNNING in methods && isModelName(name)) {
                    found += VeoModel(name, model["displayName"].string()?.takeIf { it.isNotBlank() } ?: name.removePrefix("models/"))
                }
            }
            pageToken = root["nextPageToken"].string()?.takeIf { it.isNotEmpty() } ?: break
        }
        return CloudOutcome.Ok(found)
    }

    /**
     * Starts a [seconds]-long [aspect] video of [prompt] with [model], from [image] (a JPEG) when
     * there is one, and gives the operation's name. Counted.
     */
    suspend fun start(model: String, prompt: String, image: ByteArray?, aspect: VideoAspect, seconds: Int): CloudOutcome<String> {
        if (!isModelName(model)) return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        val body = buildJsonObject {
            put(
                "instances",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("prompt", prompt)
                            if (image != null) {
                                putJsonObject("image") {
                                    put("bytesBase64Encoded", Base64.getEncoder().encodeToString(image))
                                    put("mimeType", JPEG)
                                }
                            }
                        },
                    )
                },
            )
            putJsonObject("parameters") {
                put("aspectRatio", aspect.ratio)
                put("durationSeconds", seconds)
            }
        }.toString().toRequestBody(JSON)
        val reply = http.send(AiProviderId.GEMINI, counts = true) { key ->
            Request.Builder().url(http.url(AiProviderId.GEMINI, "$VERSION/$model:predictLongRunning")).keyed(AiProviderId.GEMINI, key).post(body).build()
        }
        return when (reply) {
            is CloudReply.Failed -> CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> jsonObject(reply.text())?.get("name").string()?.takeIf(::isOperationName)
                ?.let { CloudOutcome.Ok(it) }
                ?: CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        }
    }

    /** Where [operation] stands. Not counted. */
    suspend fun check(operation: String): CloudOutcome<VeoCheck> {
        if (!isOperationName(operation)) return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        val reply = http.send(AiProviderId.GEMINI, counts = false) { key ->
            Request.Builder().url(http.url(AiProviderId.GEMINI, "$VERSION/$operation")).keyed(AiProviderId.GEMINI, key).get().build()
        }
        val text = when (reply) {
            is CloudReply.Failed -> return CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> reply.text()
        }
        val root = jsonObject(text) ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        if ((root["done"] as? JsonPrimitive)?.booleanOrNull != true) return CloudOutcome.Ok(VeoCheck.Running)
        if (root["error"] is JsonObject) return CloudOutcome.Ok(VeoCheck.Failed(CloudErrors.providerText(text).orEmpty()))
        val answer = ((root["response"] as? JsonObject)?.get("generateVideoResponse") as? JsonObject)
        val uri = ((answer?.get("generatedSamples") as? JsonArray)?.firstOrNull() as? JsonObject)
            ?.let { it["video"] as? JsonObject }?.get("uri").string()?.takeIf { it.isNotBlank() }
        val filtered = (answer?.get("raiMediaFilteredCount") as? JsonPrimitive)?.doubleOrNull?.let { it > 0 } == true
        return CloudOutcome.Ok(
            when {
                uri != null -> VeoCheck.Done(uri)
                filtered -> VeoCheck.Filtered
                else -> VeoCheck.Failed("")
            },
        )
    }

    /** Downloads the finished video at [videoUri]; the key goes only to Google's own host. */
    suspend fun download(videoUri: String, target: File): CloudOutcome<File> = http.download(AiProviderId.GEMINI, videoUri, target)

    internal companion object {
        const val VERSION = "v1beta"
        const val MODELS = "$VERSION/models"
        const val MAX_PAGES = 5
        private const val PAGE_SIZE = "1000"
        private const val VEO = "veo"
        private const val LONG_RUNNING = "predictLongRunning"
        private const val JPEG = "image/jpeg"
        private val JSON = "application/json".toMediaType()
        private val MODEL_NAME = Regex("models/[A-Za-z0-9._-]+")
        private val OPERATION_NAME = Regex("[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*")

        /** "models/<id>", with nothing that could leave the models path. */
        fun isModelName(name: String): Boolean = MODEL_NAME.matches(name) && ".." !in name

        /** An operation's name: path segments of plain characters only. */
        fun isOperationName(name: String): Boolean = name.length <= 512 && OPERATION_NAME.matches(name) && name.split('/').none { it == "." || it == ".." }

        private fun jsonObject(text: String): JsonObject? = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        }

        private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
