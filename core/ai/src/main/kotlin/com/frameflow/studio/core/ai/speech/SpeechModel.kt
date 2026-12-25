package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.model.ai.EngineState
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.SpeechRecognition
import com.google.mlkit.genai.speechrecognition.SpeechRecognizer
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import com.google.mlkit.genai.speechrecognition.speechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.speechRecognizerRequest
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile

/** Recognises speech in 16 kHz mono WAVs. */
internal interface SpeechModel {
    /** Whether the model for the language [tag] is on the phone, can be downloaded, or cannot be had. */
    suspend fun state(tag: String): EngineState

    /** Downloads the model for [tag], giving the share downloaded; fails with an exception when it cannot. */
    fun download(tag: String): Flow<Float>

    /** The words heard in [wav], each with its start in milliseconds from the start of the file. */
    suspend fun hear(wav: File, tag: String): List<TimedText>
}

/** ML Kit's on-device speech recognition, basic mode: one recognizer for each call, closed after it. */
internal class MlKitSpeechModel : SpeechModel {
    private fun recognizer(tag: String): SpeechRecognizer = SpeechRecognition.getClient(
        speechRecognizerOptions {
            locale = Locale.forLanguageTag(tag)
            preferredMode = SpeechRecognizerOptions.Mode.MODE_BASIC
        },
    )

    override suspend fun state(tag: String): EngineState {
        val recognizer = recognizer(tag)
        try {
            return when (recognizer.checkStatus()) {
                FeatureStatus.AVAILABLE -> EngineState.READY
                FeatureStatus.DOWNLOADABLE -> EngineState.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> EngineState.DOWNLOADING
                else -> EngineState.UNAVAILABLE
            }
        } finally {
            recognizer.close()
        }
    }

    override fun download(tag: String): Flow<Float> = flow {
        val recognizer = recognizer(tag)
        try {
            var totalBytes = 0L
            recognizer.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        totalBytes = status.bytesToDownload
                        emit(0f)
                    }
                    is DownloadStatus.DownloadProgress ->
                        if (totalBytes > 0) emit((status.totalBytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f))
                    is DownloadStatus.DownloadCompleted -> emit(1f)
                    is DownloadStatus.DownloadFailed -> throw IOException("The speech model was not downloaded", status.e)
                    else -> Unit
                }
            }
        } finally {
            recognizer.close()
        }
    }

    override suspend fun hear(wav: File, tag: String): List<TimedText> {
        val recognizer = recognizer(tag)
        try {
            val source = AudioSource.fromFile(wav)
            try {
                val request = speechRecognizerRequest {
                    audioSource = source
                    recognitionOptions { enableWordTiming = true }
                }
                val words = mutableListOf<TimedText>()
                var failure: GenAiException? = null
                recognizer.startRecognition(request)
                    .transformWhile { response ->
                        when (response) {
                            is SpeechRecognizerResponse.FinalTextResponse -> {
                                emit(response)
                                true
                            }
                            is SpeechRecognizerResponse.ErrorResponse -> {
                                failure = response.e
                                false
                            }
                            is SpeechRecognizerResponse.CompletedResponse -> false
                            else -> true
                        }
                    }
                    .collect { final -> final.wordTimings.mapTo(words) { TimedText(it.text, it.timestampMs) } }
                failure?.let {
                    // Too little sound to hear anything in is not an error: nothing was said.
                    if (it.errorCode != GenAiException.ErrorCode.REQUEST_TOO_SMALL) throw IOException("Speech recognition failed: ${it.errorCode}", it)
                }
                return words
            } finally {
                source.close()
            }
        } finally {
            recognizer.close()
        }
    }
}
