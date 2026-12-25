package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Stability AI's REST API with the person's own key: Erase, the Fast and Conservative upscalers,
 * Stable Image Core and Stable Audio 2.5. Every request is a multipart form; every paid one is
 * counted. A result the provider blurred for its content rules is never kept.
 */
@Singleton
class StabilityClient internal constructor(
    private val http: CloudHttp,
    private val pollMillis: Long,
    private val maxWaitMillis: Long,
) {
    @Inject
    constructor(http: CloudHttp) : this(http, POLL_MILLIS, MAX_WAIT_MILLIS)

    /** Removes from [image] (a piece of the photo) what [mask] covers: a white-on-black PNG of the same size. */
    suspend fun erase(image: ByteArray, imageType: String, mask: ByteArray, target: File): CloudOutcome<File> =
        picture(ERASE, target) {
            addFormDataPart("image", fileName("tile", imageType), image.toRequestBody(imageType.toMediaType()))
            addFormDataPart("mask", "mask.png", mask.toRequestBody(PNG))
        }

    /** [image] at four times its size. */
    suspend fun upscaleFast(image: ByteArray, imageType: String, target: File): CloudOutcome<File> =
        picture(UPSCALE_FAST, target) {
            addFormDataPart("image", fileName("image", imageType), image.toRequestBody(imageType.toMediaType()))
        }

    /** [image] with its detail restored, at about 4 MP, as [prompt] describes it. */
    suspend fun upscaleConservative(image: ByteArray, imageType: String, prompt: String, target: File): CloudOutcome<File> =
        picture(UPSCALE_CONSERVATIVE, target) {
            addFormDataPart("image", fileName("image", imageType), image.toRequestBody(imageType.toMediaType()))
            addFormDataPart("prompt", prompt)
        }

    /** A picture of [prompt] in [aspect], leaving out [negative], in [style]. */
    suspend fun generate(prompt: String, aspect: ImageAspect, negative: String?, style: ImageStyle?, target: File): CloudOutcome<File> =
        picture(GENERATE, target) {
            addFormDataPart("prompt", prompt)
            addFormDataPart("aspect_ratio", aspect.ratio)
            negative?.takeIf { it.isNotBlank() }?.let { addFormDataPart("negative_prompt", it) }
            style?.let { addFormDataPart("style_preset", it.preset) }
        }

    /**
     * [seconds] of music as [prompt] describes it, as an MP3 in [target]. When the service answers
     * with a job id instead, the result is asked for every [pollMillis], for at most [maxWaitMillis].
     */
    suspend fun music(prompt: String, seconds: Int, target: File): CloudOutcome<File> {
        val form = form(MP3) {
            addFormDataPart("prompt", prompt)
            addFormDataPart("duration", seconds.toString())
            addFormDataPart("model", AUDIO_MODEL)
        }
        val reply = http.sendToFile(AiProviderId.STABILITY, counts = true, target) { key -> post(MUSIC, key, AUDIO_ACCEPT, form) }
        val ok = when (reply) {
            is CloudReply.Failed -> return CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> reply
        }
        if (ok.file != null) return kept(ok, target)
        val id = jsonObject(ok.text())?.get("id")?.stringValue()?.takeIf(::isJobId)
            ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        return withTimeoutOrNull(maxWaitMillis) { awaitMusic(id, target) } ?: run {
            target.delete()
            CloudOutcome.Failed(CloudError.TimedOut)
        }
    }

    /** The credits left on the account. Not counted. */
    suspend fun credits(): CloudOutcome<Double> {
        val reply = http.send(AiProviderId.STABILITY, counts = false) { key ->
            Request.Builder().url(http.url(AiProviderId.STABILITY, BALANCE)).keyed(AiProviderId.STABILITY, key)
                .header("Accept", "application/json").get().build()
        }
        return when (reply) {
            is CloudReply.Failed -> CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> (jsonObject(reply.text())?.get("credits") as? JsonPrimitive)
                ?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
                ?.let { CloudOutcome.Ok(it) }
                ?: CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        }
    }

    private suspend fun awaitMusic(id: String, target: File): CloudOutcome<File> {
        while (true) {
            delay(pollMillis)
            val reply = http.sendToFile(AiProviderId.STABILITY, counts = false, target) { key ->
                Request.Builder().url(http.url(AiProviderId.STABILITY, "$MUSIC_RESULTS/$id")).keyed(AiProviderId.STABILITY, key)
                    .header("Accept", AUDIO_ACCEPT).get().build()
            }
            val ok = when (reply) {
                is CloudReply.Failed -> {
                    target.delete()
                    return CloudOutcome.Failed(reply.error)
                }
                is CloudReply.Ok -> reply
            }
            if (ok.code == STILL_WORKING) {
                // A 202's body is only its status, wherever it was written.
                ok.file?.delete()
                continue
            }
            return kept(ok, target)
        }
    }

    private suspend fun picture(path: String, target: File, fill: MultipartBody.Builder.() -> Unit): CloudOutcome<File> {
        val form = form(PNG_FORMAT, fill)
        return when (val reply = http.sendToFile(AiProviderId.STABILITY, counts = true, target) { key -> post(path, key, IMAGE_ACCEPT, form) }) {
            is CloudReply.Failed -> CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> kept(reply, target)
        }
    }

    /** [target] when [reply] wrote a whole, unfiltered result there; otherwise nothing is kept. */
    private fun kept(reply: CloudReply.Ok, target: File): CloudOutcome<File> {
        val error = when {
            reply.file == null || reply.code != OK -> CloudError.UnexpectedAnswer
            reply.headers[FINISH_REASON].equals(CONTENT_FILTERED, ignoreCase = true) -> CloudError.ContentFiltered
            else -> null
        }
        if (error == null) return CloudOutcome.Ok(target)
        target.delete()
        return CloudOutcome.Failed(error)
    }

    private fun post(path: String, key: String, accept: String, body: RequestBody): Request =
        Request.Builder().url(http.url(AiProviderId.STABILITY, path)).keyed(AiProviderId.STABILITY, key)
            .header("Accept", accept).post(body).build()

    private fun form(outputFormat: String, fill: MultipartBody.Builder.() -> Unit): MultipartBody =
        MultipartBody.Builder().setType(MultipartBody.FORM).apply(fill).addFormDataPart("output_format", outputFormat).build()

    internal companion object {
        const val POLL_MILLIS = 5_000L
        const val MAX_WAIT_MILLIS = 600_000L
        const val ERASE = "v2beta/stable-image/edit/erase"
        const val UPSCALE_FAST = "v2beta/stable-image/upscale/fast"
        const val UPSCALE_CONSERVATIVE = "v2beta/stable-image/upscale/conservative"
        const val GENERATE = "v2beta/stable-image/generate/core"
        const val MUSIC = "v2beta/audio/stable-audio-2/text-to-audio"
        const val MUSIC_RESULTS = "v2beta/audio/results"
        const val BALANCE = "v1/user/balance"
        const val AUDIO_MODEL = "stable-audio-2.5"
        private const val IMAGE_ACCEPT = "image/*"
        private const val AUDIO_ACCEPT = "audio/*"
        private const val PNG_FORMAT = "png"
        private const val MP3 = "mp3"
        private const val FINISH_REASON = "finish-reason"
        private const val CONTENT_FILTERED = "CONTENT_FILTERED"
        private const val OK = 200
        private const val STILL_WORKING = 202
        private val PNG = "image/png".toMediaType()

        /** `<base>.<extension>` for an image of [type]. */
        fun fileName(base: String, type: String): String = base + "." + when (type.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/webp" -> "webp"
            else -> "png"
        }

        /** A job id is only ever letters, digits, '-' and '_'; anything else is not put in a path. */
        fun isJobId(id: String): Boolean = id.length in 1..128 && id.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }

        private fun jsonObject(text: String): JsonObject? = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        }

        private fun kotlinx.serialization.json.JsonElement.stringValue(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
