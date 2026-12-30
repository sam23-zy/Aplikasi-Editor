package com.frameflow.studio.feature.settings.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceMaker
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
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

/**
 * A model the phone downloads (Google Play services, or AICore for Gemini Nano): its [state], why it
 * cannot run, and how far a download from this page has come ([progress], 0..1 in whole percent).
 */
data class EngineRow(val engine: AiEngine, val state: EngineState, val reason: UnavailableReason? = null, val progress: Float? = null)

/**
 * A language speech recognition can listen in: its [state], how far its download has come, or
 * [waiting] for the one before it, as languages download one at a time.
 */
data class LanguageRow(val tag: String, val state: EngineState, val progress: Float? = null, val waiting: Boolean = false)

/** The phone's text-to-speech engine, by [engineName], with [count] voices that work offline. */
data class VoicesRow(
    val engineName: String? = null,
    val count: Int = 0,
    val state: EngineState = EngineState.UNAVAILABLE,
    val reason: UnavailableReason? = null,
)

/** Each on-phone engine as the phone has it; [speechUnavailable] says why it cannot listen at all, when it cannot. */
data class AiOnPhoneUiState(
    val subjects: EngineRow = EngineRow(AiEngine.SUBJECTS, EngineState.UNAVAILABLE),
    val faces: EngineRow = EngineRow(AiEngine.FACES, EngineState.UNAVAILABLE),
    val nano: EngineRow = EngineRow(AiEngine.GEMINI_NANO, EngineState.UNAVAILABLE),
    val speech: List<LanguageRow> = emptyList(),
    val speechUnavailable: UnavailableReason? = null,
    val voices: VoicesRow = VoicesRow(),
    val loaded: Boolean = false,
)

/** What a download says when it could not finish. */
sealed interface AiOnPhoneMessage {
    data object DownloadFailed : AiOnPhoneMessage
}

/**
 * AI on this phone: the models Google Play services downloads, Gemini Nano, speech recognition's
 * languages and the phone's voices, each as it is now, with a way to download what can be.
 */
@HiltViewModel
class AiOnPhoneViewModel @Inject constructor(
    private val engines: AiEngines,
    private val installer: EngineInstaller,
    private val speech: SpeechListener,
    private val voices: VoiceMaker,
) : ViewModel() {
    private val _state = MutableStateFlow(AiOnPhoneUiState())
    val state: StateFlow<AiOnPhoneUiState> = _state.asStateFlow()

    private val _messages = Channel<AiOnPhoneMessage>(Channel.BUFFERED)
    val messages: Flow<AiOnPhoneMessage> = _messages.receiveAsFlow()

    private var reading: Job? = null
    private val installing = mutableMapOf<AiEngine, Job>()
    private val languagesToDownload = ArrayDeque<String>()
    private var languageDownloads: Job? = null

    init {
        refresh()
    }

    /** Asks every engine again, as on return from Android's voice settings; downloads under way carry on. */
    fun refresh() {
        reading?.cancel()
        reading = viewModelScope.launch {
            val languages = async { orNull { speech.languages() }.orEmpty() }
            val states = engines.states()
            // After the engine check, which also starts the voices and lets them go. They are counted, then let go
            // again: nothing on this page speaks.
            val offline = try {
                orNull { voices.voices() }
            } finally {
                voices.release()
            }
            _state.update { merged(it, states, languages.await(), offline) }
        }
    }

    /** Downloads [engine]'s model now rather than when it is first used. */
    fun download(engine: AiEngine) {
        if (engine !in DOWNLOADS || engine in installing) return
        if (rowOf(engine).state != EngineState.DOWNLOADABLE) return
        changeRow(engine) { it.copy(state = EngineState.DOWNLOADING, reason = null, progress = 0f) }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val after = try {
                installer.install(engine) { share -> changeRow(engine) { it.atProgress(share) } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                EngineStatus(EngineState.DOWNLOADABLE)
            } finally {
                installing.remove(engine)
            }
            changeRow(engine) { EngineRow(engine, after.state, after.reason) }
            if (after.state == EngineState.DOWNLOADABLE) _messages.send(AiOnPhoneMessage.DownloadFailed)
        }
        installing[engine] = job
        job.start()
    }

    /** Downloads speech recognition's model for [tag], after any language already downloading. */
    fun downloadLanguage(tag: String) {
        val row = _state.value.speech.firstOrNull { it.tag == tag } ?: return
        if (row.waiting || row.progress != null || row.state != EngineState.DOWNLOADABLE) return
        languagesToDownload.addLast(tag)
        changeLanguage(tag) { it.copy(waiting = true) }
        if (languageDownloads == null) downloadLanguages()
    }

    private fun downloadLanguages() {
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                while (true) {
                    val tag = languagesToDownload.removeFirstOrNull() ?: break
                    changeLanguage(tag) { it.copy(state = EngineState.DOWNLOADING, waiting = false, progress = 0f) }
                    val after = try {
                        speech.download(tag) { share -> changeLanguage(tag) { it.atProgress(share) } }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        EngineState.DOWNLOADABLE
                    }
                    changeLanguage(tag) { LanguageRow(tag, after) }
                    if (after == EngineState.DOWNLOADABLE) _messages.send(AiOnPhoneMessage.DownloadFailed)
                }
            } finally {
                languageDownloads = null
            }
        }
        languageDownloads = job
        job.start()
    }

    /** What was read, keeping the rows of downloads under way from this page as they are. */
    private fun merged(old: AiOnPhoneUiState, states: Map<AiEngine, EngineStatus>, languages: List<SpeechLanguage>, offline: VoiceList?): AiOnPhoneUiState {
        fun row(engine: AiEngine): EngineRow {
            if (engine in installing) return old.rowOf(engine)
            val status = states[engine] ?: EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
            return EngineRow(engine, status.state, status.reason)
        }
        val speechStatus = states[AiEngine.SPEECH]
        val speechUnavailable = when {
            speechStatus?.state == EngineState.UNAVAILABLE -> speechStatus.reason ?: UnavailableReason.NOT_SUPPORTED
            languages.isEmpty() -> UnavailableReason.NOT_SUPPORTED
            else -> null
        }
        val busy = old.speech.filter { it.waiting || it.progress != null }.associateBy { it.tag }
        val rows = if (speechUnavailable != null) emptyList() else languages.map { busy[it.tag] ?: LanguageRow(it.tag, it.state) }
        val voicesRow = when {
            offline == null -> VoicesRow(null, 0, EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
            offline.voices.isEmpty() -> VoicesRow(offline.engineName, 0, EngineState.UNAVAILABLE, UnavailableReason.NO_OFFLINE_VOICE)
            else -> VoicesRow(offline.engineName, offline.voices.size, EngineState.READY)
        }
        return old.copy(
            subjects = row(AiEngine.SUBJECTS),
            faces = row(AiEngine.FACES),
            nano = row(AiEngine.GEMINI_NANO),
            speech = rows,
            speechUnavailable = speechUnavailable,
            voices = voicesRow,
            loaded = true,
        )
    }

    private fun rowOf(engine: AiEngine): EngineRow = _state.value.rowOf(engine)

    private fun changeRow(engine: AiEngine, change: (EngineRow) -> EngineRow) {
        _state.update { state ->
            when (engine) {
                AiEngine.SUBJECTS -> state.copy(subjects = change(state.subjects))
                AiEngine.FACES -> state.copy(faces = change(state.faces))
                AiEngine.GEMINI_NANO -> state.copy(nano = change(state.nano))
                else -> state
            }
        }
    }

    private fun changeLanguage(tag: String, change: (LanguageRow) -> LanguageRow) {
        _state.update { state -> state.copy(speech = state.speech.map { if (it.tag == tag) change(it) else it }) }
    }
}

private fun AiOnPhoneUiState.rowOf(engine: AiEngine): EngineRow = when (engine) {
    AiEngine.FACES -> faces
    AiEngine.GEMINI_NANO -> nano
    else -> subjects
}

/** The engines this page downloads. */
private val DOWNLOADS = setOf(AiEngine.SUBJECTS, AiEngine.FACES, AiEngine.GEMINI_NANO)

/** What [read] gives, or null when the engine could not say. */
private suspend fun <T> orNull(read: suspend () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private fun EngineRow.atProgress(share: Float): EngineRow = wholePercent(share).let { if (it == progress) this else copy(progress = it) }

private fun LanguageRow.atProgress(share: Float): LanguageRow = wholePercent(share).let { if (it == progress) this else copy(progress = it) }

private fun wholePercent(share: Float): Float = (share.coerceIn(0f, 1f) * PERCENT).toInt() / PERCENT

private const val PERCENT = 100f
