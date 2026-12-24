package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.EngineState
import kotlinx.coroutines.CompletableDeferred

/**
 * Offers [languages], hears [captionsResult] in a project and [transcribeResult] in a file;
 * [requests] lists "captions:<tag>", "transcribe:<uri>:<tag>" and "download:<tag>". A download
 * reports half, then sets the language to [downloadResult]. While [gate] is set, each call
 * reports [gateProgress] (half the download, for a download) and waits.
 */
class FakeSpeechListener : SpeechListener {
    var languages: List<SpeechLanguage> = listOf(
        SpeechLanguage("en-US", EngineState.READY),
        SpeechLanguage("ms-MY", EngineState.DOWNLOADABLE),
        SpeechLanguage("id-ID", EngineState.DOWNLOADABLE),
    )
    var captionsResult: HeardResult = HeardResult.NoSpeech
    var transcribeResult: HeardResult = HeardResult.NoSpeech
    var downloadResult: EngineState = EngineState.READY
    var gate: CompletableDeferred<Unit>? = null
    var gateProgress: AiProgress = AiProgress.Working(0.5f)
    val requests = mutableListOf<String>()

    override suspend fun languages(): List<SpeechLanguage> = languages

    override suspend fun download(languageTag: String, onProgress: (Float) -> Unit): EngineState {
        requests += "download:$languageTag"
        onProgress(0f)
        gate?.let {
            onProgress(0.5f)
            it.await()
        }
        onProgress(1f)
        languages = languages.map { if (it.tag == languageTag) it.copy(state = downloadResult) else it }
        return downloadResult
    }

    override suspend fun captions(projectId: String, document: ProjectDocument, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult {
        requests += "captions:$languageTag"
        pause(onProgress)
        return captionsResult
    }

    override suspend fun transcribe(uri: String, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult {
        requests += "transcribe:$uri:$languageTag"
        pause(onProgress)
        return transcribeResult
    }

    private suspend fun pause(onProgress: (AiProgress) -> Unit) {
        onProgress(AiProgress.Working(0f))
        gate?.let {
            onProgress(gateProgress)
            it.await()
        }
        onProgress(AiProgress.Working(1f))
    }
}
