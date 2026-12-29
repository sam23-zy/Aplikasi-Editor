package com.frameflow.studio.core.ai.cloud

import android.content.Context
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.speech.DecoderPcm
import com.frameflow.studio.core.ai.speech.SpeechAudio
import com.frameflow.studio.core.ai.speech.SpeechItem
import com.frameflow.studio.core.ai.speech.SpeechItems
import com.frameflow.studio.core.ai.speech.TimedText
import com.frameflow.studio.core.ai.speech.WindowedHearing
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.files.cacheFolder
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.hasSound
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * Groq's Whisper transcription. The sound goes through the same 16 kHz windows the phone's
 * recogniser hears (at most ten minutes, so under Groq's 25 MB), one counted request a window, each
 * window deleted once it has been heard. Nothing is read before the key and consent are checked.
 */
class GroqTranscriber internal constructor(
    private val http: CloudHttp,
    private val gate: CloudGate,
    private val accounts: CloudAccounts,
    private val locator: MediaLocator,
    private val probe: MediaProbe,
    audio: SpeechAudio,
    cacheDir: File,
    io: CoroutineDispatcher,
) : CloudListener {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        http: CloudHttp,
        gate: CloudGate,
        accounts: CloudAccounts,
        locator: MediaLocator,
        probe: MediaProbe,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(http, gate, accounts, locator, probe, SpeechAudio(DecoderPcm(PcmDecoder(context))), File(context.cacheFolder(), CACHE_FOLDER), io)

    private val hearing = WindowedHearing(audio, cacheDir, io)

    override suspend fun captions(projectId: String, document: ProjectDocument, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult> {
        gate.refusal(AiProviderId.GROQ, counts = true)?.let { return CloudOutcome.Failed(it) }
        val items = SpeechItems.of(document).mapNotNull { item -> document.asset(item.assetId)?.let { locator.uriOf(it, projectId) to item } }
        if (items.isEmpty()) return CloudOutcome.Ok(HeardResult.NoSpeech)
        if (SpeechItems.totalUs(items.map { it.second }) > SpeechItems.MAX_TOTAL_US) return CloudOutcome.Ok(HeardResult.TooLong)
        return listen(items, language, document.durationUs, onProgress)
    }

    override suspend fun transcribe(uri: String, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult> {
        gate.refusal(AiProviderId.GROQ, counts = true)?.let { return CloudOutcome.Failed(it) }
        val asset = probe.probe(uri).getOrNull() ?: return CloudOutcome.Ok(HeardResult.Failed(AiFailure.UNREADABLE))
        if (!asset.hasSound) return CloudOutcome.Ok(HeardResult.NoSpeech)
        val lengthUs = asset.durationUs
        if (lengthUs <= 0) return CloudOutcome.Ok(HeardResult.Failed(AiFailure.UNREADABLE))
        if (lengthUs > SpeechItems.MAX_TOTAL_US) return CloudOutcome.Ok(HeardResult.TooLong)
        val whole = SpeechItem(clipId = "", assetId = asset.id, sourceStartUs = 0, sourceEndUs = lengthUs, timelineStartUs = 0, speed = 1f)
        return listen(listOf(uri to whole), language, lengthUs, onProgress)
    }

    private suspend fun listen(items: List<Pair<String, SpeechItem>>, language: String?, lengthUs: Long, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult> {
        val model = accounts.groqModel.first()
        val code = language?.let(::languageCode)
        return try {
            CloudOutcome.Ok(hearing.hear(items, lengthUs, onProgress) { wav -> hearWindow(wav, model, code) })
        } catch (e: CloudRefusedException) {
            CloudOutcome.Failed(e.error)
        }
    }

    private suspend fun hearWindow(wav: File, model: GroqModel, language: String?): List<TimedText> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "audio.wav", wav.asRequestBody(WAV))
            .addFormDataPart("model", model.id)
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("timestamp_granularities[]", "word")
            .addFormDataPart("timestamp_granularities[]", "segment")
            .addFormDataPart("temperature", "0")
            .apply { language?.let { addFormDataPart("language", it) } }
            .build()
        val reply = http.send(AiProviderId.GROQ, counts = true) { key ->
            Request.Builder().url(http.url(AiProviderId.GROQ, PATH)).keyed(AiProviderId.GROQ, key).post(body).build()
        }
        return when (reply) {
            is CloudReply.Failed -> throw CloudRefusedException(reply.error)
            is CloudReply.Ok -> GroqWords.parse(reply.text()) ?: throw CloudRefusedException(CloudError.UnexpectedAnswer)
        }
    }

    internal companion object {
        const val PATH = "openai/v1/audio/transcriptions"
        const val CACHE_FOLDER = "speech-cloud"
        private val WAV = "audio/wav".toMediaType()

        /**
         * The ISO-639-1 code of a BCP-47 tag ("ms-MY" is "ms"). Read from the tag itself: Java's
         * Locale would turn Indonesian's "id" into the old "in", which Groq does not know.
         */
        fun languageCode(tag: String): String? =
            tag.split('-', '_').first().lowercase().takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } }
    }
}

/** Reads Groq's verbose JSON: timed words, or else each segment's words spread over its time. */
internal object GroqWords {
    /** The words heard, an empty list for silence, or null when this is not Groq's answer. */
    fun parse(text: String): List<TimedText>? {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            return null
        } as? JsonObject ?: return null
        val words = (root["words"] as? JsonArray).orEmpty().mapNotNull { element ->
            val word = element as? JsonObject ?: return@mapNotNull null
            val said = word["word"].string()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val startMs = word["start"].millis() ?: return@mapNotNull null
            TimedText(said, startMs, word["end"].millis())
        }
        if (words.isNotEmpty()) return words
        val segments = root["segments"] as? JsonArray
            ?: return if ("words" in root || "text" in root) emptyList() else null
        return segments.flatMap { element ->
            val segment = element as? JsonObject ?: return@flatMap emptyList()
            val said = segment["text"].string()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
            val startMs = segment["start"].millis() ?: return@flatMap emptyList()
            val endMs = segment["end"].millis()?.coerceAtLeast(startMs) ?: startMs
            val each = (endMs - startMs).toDouble() / said.size.coerceAtLeast(1)
            said.mapIndexed { i, word ->
                TimedText(word, startMs + (i * each).roundToLong(), startMs + ((i + 1) * each).roundToLong())
            }
        }
    }

    private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonElement?.millis(): Long? =
        (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 }?.let { (it * 1000).roundToLong() }
}
