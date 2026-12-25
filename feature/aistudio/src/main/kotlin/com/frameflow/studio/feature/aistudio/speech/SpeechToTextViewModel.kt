package com.frameflow.studio.feature.aistudio.speech

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.ai.engine.overall
import com.frameflow.studio.core.ai.speech.CaptionCues
import com.frameflow.studio.core.ai.speech.Paragraph
import com.frameflow.studio.core.ai.speech.SpeechLanguages
import com.frameflow.studio.core.ai.speech.Transcript
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.files.DocumentStreams
import com.frameflow.studio.core.model.Srt
import com.frameflow.studio.core.model.ai.EngineState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where Speech to text is: waiting for a file, listening to it, or what was heard. */
sealed interface SpeechToTextPhase {
    data object Choosing : SpeechToTextPhase

    /** [progress] of the file heard, or, while [downloading], of the language's speech model. */
    data class Listening(val progress: Float, val downloading: Boolean) : SpeechToTextPhase

    /** The transcript, in paragraphs broken at pauses. */
    data class Done(val paragraphs: List<Paragraph>) : SpeechToTextPhase

    data object NoSpeech : SpeechToTextPhase

    /** The file is longer than one run listens to. */
    data object TooLong : SpeechToTextPhase

    data class Failed(val failure: AiFailure) : SpeechToTextPhase
}

/** The languages this phone can listen in, the one chosen (null until they are known), and the [phase]. */
data class SpeechToTextUiState(
    val languages: List<SpeechLanguage> = emptyList(),
    val selected: String? = null,
    val phase: SpeechToTextPhase = SpeechToTextPhase.Choosing,
)

/** What a save says once it is over. */
sealed interface SpeechToTextMessage {
    data object Saved : SpeechToTextMessage

    data object SaveFailed : SpeechToTextMessage
}

/**
 * Speech to text: one sound or video file, picked by the person, heard on the phone in the chosen
 * language and shown as paragraphs, to copy, share, or save as text or as subtitles.
 */
@HiltViewModel
class SpeechToTextViewModel @Inject constructor(
    private val speech: SpeechListener,
    private val locales: AppLocales,
    private val documents: DocumentStreams,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SpeechToTextUiState())
    val uiState: StateFlow<SpeechToTextUiState> = _uiState.asStateFlow()

    private val _messages = Channel<SpeechToTextMessage>(Channel.BUFFERED)
    val messages: Flow<SpeechToTextMessage> = _messages.receiveAsFlow()

    /** The languages are read first; a file picked before they are known waits for them. */
    private val languagesRead = viewModelScope.async {
        val languages = usableLanguages()
        _uiState.update { it.copy(languages = languages, selected = SpeechLanguages.preferred(languages, locales.appLanguage, locales.phone)) }
    }

    private var file: String? = null
    private var words: List<HeardWord> = emptyList()
    private var listening: Job? = null

    /** Counts the runs, so that progress reported late by one that was stopped is not shown. */
    @Volatile
    private var run = 0

    /** Listens to the sound or video at [uri] in the chosen language, in place of any file before it. */
    fun chooseFile(uri: String) {
        file = uri
        listen()
    }

    /**
     * Chooses the language to listen in; one not on this phone is refused. With a file already
     * heard, it is heard again in the new language.
     */
    fun chooseLanguage(tag: String) {
        val state = _uiState.value
        if (tag == state.selected || state.languages.none { it.tag == tag }) return
        _uiState.update { it.copy(selected = tag) }
        if (file != null && state.phase !is SpeechToTextPhase.Choosing) listen()
    }

    /** Listens to the same file again, after it failed. */
    fun retry() {
        if (file != null) listen()
    }

    /** Stops listening; nothing heard is kept, and a file can be chosen again. */
    fun cancel() {
        run++
        listening?.cancel()
        listening = null
        words = emptyList()
        _uiState.update { it.copy(phase = SpeechToTextPhase.Choosing) }
    }

    /** The transcript as text: each paragraph after its time, a blank line between them. */
    fun textFile(): String = Transcript.text(Transcript.paragraphs(words))

    /** The words as an SRT file, in cues made the way captions make them. */
    fun subtitleFile(): String = Srt.write(CaptionCues.group(words))

    /** Writes [textFile] to the document picked at [uri], and says whether it could. */
    fun saveText(uri: String) = save(uri, textFile())

    /** Writes [subtitleFile] to the document picked at [uri], and says whether it could. */
    fun saveSubtitles(uri: String) = save(uri, subtitleFile())

    private fun save(uri: String, text: String) {
        viewModelScope.launch {
            // The write finishes even if the screen closes first.
            val saved = appScope.async {
                try {
                    withContext(io) { documents.openForWriting(uri).use { it.write(text.toByteArray(Charsets.UTF_8)) } }
                    true
                } catch (_: IOException) {
                    false
                }
            }.await()
            _messages.send(if (saved) SpeechToTextMessage.Saved else SpeechToTextMessage.SaveFailed)
        }
    }

    private fun listen() {
        val uri = file ?: return
        val mine = ++run
        listening?.cancel()
        words = emptyList()
        _uiState.update { it.copy(phase = SpeechToTextPhase.Listening(0f, downloading = false)) }
        listening = viewModelScope.launch {
            languagesRead.await()
            val tag = _uiState.value.selected
            val heard = if (tag == null) {
                HeardResult.Failed(AiFailure.ENGINE_UNAVAILABLE)
            } else {
                speech.transcribe(uri, tag) { progress -> showProgress(mine, progress) }
            }
            if (mine != run) return@launch
            // Listening may have downloaded the language's model: it says so no longer.
            val languages = usableLanguages()
            val phase = when (heard) {
                is HeardResult.Heard -> {
                    val paragraphs = Transcript.paragraphs(heard.words)
                    if (paragraphs.isEmpty()) {
                        SpeechToTextPhase.NoSpeech
                    } else {
                        words = heard.words
                        SpeechToTextPhase.Done(paragraphs)
                    }
                }
                HeardResult.NoSpeech -> SpeechToTextPhase.NoSpeech
                HeardResult.TooLong -> SpeechToTextPhase.TooLong
                is HeardResult.Failed -> SpeechToTextPhase.Failed(heard.failure)
            }
            _uiState.update { state ->
                val selected = state.selected?.takeIf { tag -> languages.any { it.tag == tag } }
                    ?: SpeechLanguages.preferred(languages, locales.appLanguage, locales.phone)
                state.copy(languages = languages, selected = selected, phase = phase)
            }
        }
    }

    /** The languages this phone can listen in: one not on this phone is not offered, as it could do nothing. */
    private suspend fun usableLanguages(): List<SpeechLanguage> = speech.languages().filter { it.state != EngineState.UNAVAILABLE }

    /** Shows how far run [mine] has come, in whole percent; a run since stopped shows nothing. */
    private fun showProgress(mine: Int, progress: AiProgress) {
        if (mine != run) return
        val downloading = progress is AiProgress.Downloading
        val fraction = if (progress is AiProgress.Downloading) progress.fraction else progress.overall()
        val shown = (fraction.coerceIn(0f, 1f) * PERCENT).toInt() / PERCENT.toFloat()
        _uiState.update { state ->
            if (state.phase is SpeechToTextPhase.Listening) state.copy(phase = SpeechToTextPhase.Listening(shown, downloading)) else state
        }
    }

    private companion object {
        const val PERCENT = 100
    }
}
