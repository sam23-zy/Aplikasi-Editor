package com.frameflow.studio.core.ai.nano

import android.util.Log
import com.frameflow.studio.core.model.ai.EngineState
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.GenerateContentResponse
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.transformWhile

/**
 * Gemini Nano through ML Kit's Prompt API, which AICore runs on the phone. Errors are logged by
 * their code only (tag FfAutoEdit); the pictures, prompts and answers never are.
 */
@Singleton
class MlKitNanoModel @Inject constructor() : NanoModel {
    private val client: GenerativeModel by lazy { Generation.getClient() }

    override suspend fun status(): EngineState = try {
        when (client.checkStatus()) {
            FeatureStatus.AVAILABLE -> EngineState.READY
            FeatureStatus.DOWNLOADABLE -> EngineState.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> EngineState.DOWNLOADING
            else -> EngineState.UNAVAILABLE
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // A phone without AICore, or one too old for it, answers with an error rather than a status.
        Log.w(TAG, "Nano: no status (${(e as? GenAiException)?.errorCode ?: e.javaClass.simpleName})")
        EngineState.UNAVAILABLE
    }

    override suspend fun download(onProgress: (Float) -> Unit): NanoError? {
        var total = 0L
        var error: NanoError? = NanoError.DOWNLOAD_FAILED
        try {
            client.download()
                .transformWhile { status ->
                    emit(status)
                    status !is DownloadStatus.DownloadCompleted && status !is DownloadStatus.DownloadFailed
                }
                .collect { status ->
                    when (status) {
                        is DownloadStatus.DownloadStarted -> {
                            total = status.bytesToDownload
                            onProgress(0f)
                        }
                        is DownloadStatus.DownloadProgress -> if (total > 0) onProgress((status.totalBytesDownloaded.toFloat() / total).coerceIn(0f, 1f))
                        is DownloadStatus.DownloadCompleted -> {
                            onProgress(1f)
                            error = null
                        }
                        is DownloadStatus.DownloadFailed -> error = downloadError(status.e.errorCode)
                        else -> Unit
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GenAiException) {
            error = downloadError(e.errorCode)
        } catch (e: Exception) {
            Log.w(TAG, "Nano: download stopped (${e.javaClass.simpleName})")
            error = NanoError.DOWNLOAD_FAILED
        }
        // A download that ended without saying so is done if the model is now there.
        if (error == NanoError.DOWNLOAD_FAILED && status() == EngineState.READY) error = null
        return error
    }

    override suspend fun tokenLimit(): Int? = orNull { client.getTokenLimit().takeIf { it > 0 } }

    override suspend fun countTokens(prompt: String): Int? = orNull {
        client.countTokens(generateContentRequest(TextPart(prompt)) {}).totalTokens.takeIf { it > 0 }
    }

    override suspend fun describe(jpeg: ByteArray, prompt: String): NanoReply = generate(describing = true) {
        client.generateContent(
            generateContentRequest(ImagePart(jpeg), TextPart(prompt)) {
                maxOutputTokens = DESCRIBE_TOKENS
                temperature = DESCRIBE_TEMPERATURE
            },
        )
    }

    override suspend fun plan(prompt: String): NanoReply = generate(describing = false) {
        client.generateContent(
            generateContentRequest(TextPart(prompt)) {
                maxOutputTokens = PLAN_TOKENS
                temperature = PLAN_TEMPERATURE
                seed = Random.nextInt()
            },
        )
    }

    /** The first candidate's text, cut short when it ran out of tokens; an error by what it means for the person. */
    private suspend fun generate(describing: Boolean, call: suspend () -> GenerateContentResponse): NanoReply = try {
        val candidate = call().candidates.firstOrNull()
        if (candidate == null) {
            Log.w(TAG, "Nano: no answer")
            NanoReply.Failed(NanoError.FAILED)
        } else {
            NanoReply.Text(candidate.text, cutShort = candidate.finishReason == Candidate.FinishReason.MAX_TOKENS)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: GenAiException) {
        Log.w(TAG, "Nano: error ${e.errorCode}")
        NanoReply.Failed(NanoErrors.of(e.errorCode, describing))
    } catch (e: Exception) {
        // IllegalArgumentException for a picture that can't be read, among others.
        Log.w(TAG, "Nano: failed (${e.javaClass.simpleName})")
        NanoReply.Failed(NanoError.FAILED)
    }

    private suspend fun <T> orNull(read: suspend () -> T?): T? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Nano: no count (${(e as? GenAiException)?.errorCode ?: e.javaClass.simpleName})")
        null
    }

    private companion object {
        const val TAG = "FfAutoEdit"
        const val DESCRIBE_TOKENS = 64
        const val PLAN_TOKENS = 256
        const val DESCRIBE_TEMPERATURE = 0.2f
        const val PLAN_TEMPERATURE = 0.8f

        /** Not on this phone stays that; any other failure can be tried again. */
        fun downloadError(code: Int): NanoError =
            if (NanoErrors.of(code, describing = false) == NanoError.NOT_AVAILABLE) NanoError.NOT_AVAILABLE else NanoError.DOWNLOAD_FAILED
    }
}
