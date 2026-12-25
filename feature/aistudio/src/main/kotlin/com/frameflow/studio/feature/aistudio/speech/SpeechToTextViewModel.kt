package com.frameflow.studio.feature.aistudio.speech

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudListener
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudStart
import com.frameflow.studio.core.ai.cloud.KeyVault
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
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where Speech to text is: waiting for a file, listening to it, or what was heard. */
sealed interface SpeechToTextPhase {
    data object Choosing : SpeechToTextPhase

    /**
     * [progress] of the file heard, or, while [downloading], of the language's speech model; with
     * a [provider], the cloud job hearing it, which Cancel stops waiting for.
     */
    data class Listening(val progress: Float, val downloading: Boolean, val provider: AiProviderId? = null) : SpeechToTextPhase

    /** The transcript, in paragraphs broken at pauses. */
    data class Done(val paragraphs: List<Paragraph>) : SpeechToTextPhase

    data object NoSpeech : SpeechToTextPhase

    /** The file is longer than one run listens to. */
    data object TooLong : SpeechToTextPhase

    data class Failed(val failure: AiFailure) : SpeechToTextPhase

    /** Groq refused the file, or did not finish, for [error]'s reason. */
    data class CloudFailed(val error: CloudError) : SpeechToTextPhase
}

/**
 * The languages this phone can listen in, the one chosen (null until they are known; with Groq,
 * null lets it tell the language itself), and the [phase]; where the file is heard, whether a
 * Groq key is saved, the languages offered to Groq, and whether the screen asks before sending.
 */
data class SpeechToTextUiState(
    val languages: List<SpeechLanguage> = emptyList(),
    val selected: String? = null,
    val phase: SpeechToTextPhase = SpeechToTextPhase.Choosing,
    val hearWith: HearWith = HearWith.PHONE,
    val groqKey: KeyState = KeyState.NOT_SET,
    val groqLanguages: List<String> = emptyList(),
    val consent: Boolean = false,
)

/** What a save says once it is over; that the screen stopped waiting for a provider, which may still count it. */
sealed interface SpeechToTextMessage {
    data object Saved : SpeechToTextMessage

    data object SaveFailed : SpeechToTextMessage

    data class Stopped(val provider: AiProviderId) : SpeechToTextMessage
}

/**
 * Speech to text: one sound or video file, picked by the person, heard on the phone in the chosen
 * language, or by Groq with the person's key, and shown as paragraphs, to copy, share, or save as
 * text or as subtitles. Groq hears it as an app-wide job that goes on with the screen closed; its
 * transcript is shown when the screen is next open.
 */
@HiltViewModel
class SpeechToTextViewModel @Inject constructor(
    private val speech: SpeechListener,
    private val locales: AppLocales,
    private val documents: DocumentStreams,
    private val cloudListener: CloudListener,
    private val jobs: CloudJobs,
    private val keys: KeyVault,
    private val gate: CloudGate,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SpeechToTextUiState())
    val uiState: StateFlow<SpeechToTextUiState> = _uiState.asStateFlow()

    private val _messages = Channel<SpeechToTextMessage>(Channel.BUFFERED)
    val messages: Flow<SpeechToTextMessage> = _messages.receiveAsFlow()

    /**
     * The languages are read first, with the Groq key: a file picked before they are known waits
     * for them. Groq is chosen when the phone can listen in none of them and a Groq key is saved.
     */
    private val languagesRead = viewModelScope.async {
        val all = speech.languages()
        val languages = all.filter { it.state != EngineState.UNAVAILABLE }
        val groqKey = keys.states.first()[AiProviderId.GROQ] ?: KeyState.NOT_SET
        val selected = SpeechLanguages.preferred(languages, locales.appLanguage, locales.phone)
        val hearWith = if (selected == null && groqKey == KeyState.SAVED) HearWith.GROQ else HearWith.PHONE
        _uiState.update {
            it.copy(languages = languages, selected = selected, hearWith = hearWith, groqKey = groqKey, groqLanguages = all.map(SpeechLanguage::tag))
        }
    }

    private var file: String? = null
    private var words: List<HeardWord> = emptyList()
    private var listening: Job? = null

    /** Counts the runs, so that progress reported late by one that was stopped is not shown. */
    @Volatile
    private var run = 0

    /** The Groq job hearing the file, while it runs. */
    private var groqJobId: String? = null

    /** The Groq job waiting for the person to allow sending the file. */
    private var pending: (() -> Unit)? = null

    /** The finished Groq jobs already shown, by id: each is shown once, then let go. */
    private val shown = HashSet<String>()

    init {
        viewModelScope.launch {
            // A key saved in Settings while the screen is open lets Groq hear the file.
            keys.states.map { it[AiProviderId.GROQ] ?: KeyState.NOT_SET }.distinctUntilChanged().collect { key ->
                _uiState.update { it.copy(groqKey = key) }
            }
        }
        viewModelScope.launch {
            // After the languages, so the choice they make does not hide a transcript Groq is hearing.
            languagesRead.await()
            jobs.job(TRANSCRIPT_JOB).collect { job -> if (job != null) onGroqJob(job) }
        }
    }

    /** Listens to the sound or video at [uri] in the chosen language, in place of any file before it. */
    fun chooseFile(uri: String) {
        file = uri
        listen()
    }

    /**
     * Chooses the language to listen in. On the phone, one it cannot listen in is refused, as is
     * none; Groq hears every language offered, and with none ([tag] null) tells it itself. With a
     * file already heard, it is heard again in the new language, if it can be.
     */
    fun chooseLanguage(tag: String?) {
        val state = _uiState.value
        if (tag == state.selected) return
        when (state.hearWith) {
            HearWith.PHONE -> if (tag == null || state.languages.none { it.tag == tag }) return
            HearWith.GROQ -> if (tag != null && tag !in state.groqLanguages) return
        }
        _uiState.update { it.copy(selected = tag) }
        val phase = state.phase
        val heardOnPhone = phase is SpeechToTextPhase.Listening && phase.provider == null
        if (file != null && (phase.isResult || heardOnPhone) && canRun(_uiState.value)) listen()
    }

    /**
     * Chooses where the file is heard: Groq keeps the language chosen; back on the phone, one it
     * cannot listen in, or none, gives way to one it can. A file already heard is heard again
     * the new way, if it can be.
     */
    fun chooseHearWith(choice: HearWith) {
        val state = _uiState.value
        if (choice == state.hearWith) return
        val selected = when (choice) {
            HearWith.GROQ -> state.selected
            HearWith.PHONE -> state.selected?.takeIf { tag -> state.languages.any { it.tag == tag } }
                ?: SpeechLanguages.preferred(state.languages, locales.appLanguage, locales.phone)
        }
        _uiState.update { it.copy(hearWith = choice, selected = selected) }
        if (file != null && state.phase.isResult && canRun(_uiState.value)) listen()
    }

    /** The person allowed sending to Groq: the file waiting for it is sent. */
    fun allow() {
        if (!_uiState.value.consent) return
        val waiting = pending
        pending = null
        _uiState.update { it.copy(consent = false) }
        viewModelScope.launch {
            try {
                gate.allow(AiProviderId.GROQ)
            } catch (_: IOException) {
                // Not kept: it asks again rather than sending without it.
            }
            waiting?.invoke()
        }
    }

    /** The person did not allow sending: nothing is sent, and what was shown stays. */
    fun refuse() {
        pending = null
        _uiState.update { it.copy(consent = false) }
    }

    /** Listens to the same file again, after it failed. */
    fun retry() {
        if (file != null) listen()
    }

    /**
     * Stops listening; nothing heard is kept, and a file can be chosen again. With Groq it stops
     * waiting, and says Groq may still count the request.
     */
    fun cancel() {
        val phase = _uiState.value.phase
        if (phase is SpeechToTextPhase.Listening && phase.provider != null) {
            groqJobId?.let(jobs::cancel)
            return
        }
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
        if (!languagesRead.isCompleted) {
            // A file picked before the languages are known waits for them, and for where they say it is heard.
            viewModelScope.launch {
                languagesRead.await()
                listen()
            }
            return
        }
        if (_uiState.value.hearWith == HearWith.GROQ) listenWithGroq() else listenOnPhone()
    }

    private fun listenOnPhone() {
        val uri = file ?: return
        val mine = ++run
        listening?.cancel()
        words = emptyList()
        _uiState.update { it.copy(phase = SpeechToTextPhase.Listening(0f, downloading = false)) }
        listening = viewModelScope.launch {
            val tag = _uiState.value.selected
            val heard = if (tag == null) {
                HeardResult.Failed(AiFailure.ENGINE_UNAVAILABLE)
            } else {
                speech.transcribe(uri, tag) { progress -> showProgress(mine, progress) }
            }
            if (mine != run) return@launch
            // Listening may have downloaded the language's model: it says so no longer.
            val languages = usableLanguages()
            val phase = phaseOf(heard)
            _uiState.update { state ->
                val selected = state.selected?.takeIf { tag -> languages.any { it.tag == tag } }
                    ?: SpeechLanguages.preferred(languages, locales.appLanguage, locales.phone)
                state.copy(languages = languages, selected = selected, phase = phase)
            }
        }
    }

    /**
     * Sends the file to Groq as app-wide job [TRANSCRIPT_JOB], once the person allows it; any
     * other refusal (no key, the monthly limit) says why and sends nothing. What is shown stays
     * until the job shows itself.
     */
    private fun listenWithGroq() {
        val uri = file ?: return
        // A run on the phone still going is stopped: one listens at a time.
        run++
        listening?.cancel()
        listening = null
        val tag = _uiState.value.selected
        // The job outlives the screen: it holds the listener, not the view model.
        val listener = cloudListener
        viewModelScope.launch {
            val started = jobs.start(TRANSCRIPT_JOB, CloudJobKind.TRANSCRIPT, AiProviderId.GROQ, note = uri) {
                when (val heard = listener.transcribe(uri, tag) { progress(it.overall()) }) {
                    is CloudOutcome.Ok -> CloudOutcome.Ok(CloudOutput.Heard(heard.value))
                    is CloudOutcome.Failed -> heard
                }
            }
            if (started is CloudStart.Blocked) {
                if (started.error == CloudError.NeedsConsent) {
                    pending = ::listenWithGroq
                    _uiState.update { it.copy(consent = true) }
                } else {
                    words = emptyList()
                    _uiState.update { it.copy(phase = SpeechToTextPhase.CloudFailed(started.error)) }
                }
            }
        }
    }

    /** Shows Groq's job hearing the file while it runs; once it ends, what it heard, why not, or that it stopped. */
    private fun onGroqJob(job: CloudJob) {
        when (val state = job.state) {
            is CloudJobState.Running -> {
                groqJobId = job.id
                file = job.note ?: file
                val progress = state.progress?.let { (it.coerceIn(0f, 1f) * PERCENT).toInt() / PERCENT.toFloat() } ?: 0f
                _uiState.update {
                    it.copy(hearWith = HearWith.GROQ, phase = SpeechToTextPhase.Listening(progress, downloading = false, provider = job.provider))
                }
                return
            }
            is CloudJobState.Done -> {
                if (!shown.add(job.id)) return
                file = job.note ?: file
                val heard = (state.output as? CloudOutput.Heard)?.result
                val phase = if (heard == null) {
                    words = emptyList()
                    SpeechToTextPhase.CloudFailed(CloudError.UnexpectedAnswer)
                } else {
                    phaseOf(heard)
                }
                _uiState.update { it.copy(hearWith = HearWith.GROQ, phase = phase) }
            }
            is CloudJobState.Failed -> {
                if (!shown.add(job.id)) return
                words = emptyList()
                _uiState.update { it.copy(phase = SpeechToTextPhase.CloudFailed(state.error)) }
            }
            CloudJobState.Cancelled -> {
                if (!shown.add(job.id)) return
                words = emptyList()
                _uiState.update { it.copy(phase = SpeechToTextPhase.Choosing) }
                _messages.trySend(SpeechToTextMessage.Stopped(job.provider))
            }
        }
        groqJobId = null
        appScope.launch { jobs.dismiss(job.id) }
    }

    /** What [heard] shows; the words are kept for the text and subtitle files when there are some. */
    private fun phaseOf(heard: HeardResult): SpeechToTextPhase {
        words = emptyList()
        return when (heard) {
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
    }

    /** Whether a file can be heard the way chosen: on the phone, in a language it has; with Groq, with its key saved. */
    private fun canRun(state: SpeechToTextUiState): Boolean = when (state.hearWith) {
        HearWith.PHONE -> state.selected != null
        HearWith.GROQ -> state.groqKey == KeyState.SAVED
    }

    /** A phase showing what became of a file heard. */
    private val SpeechToTextPhase.isResult: Boolean
        get() = this !is SpeechToTextPhase.Choosing && this !is SpeechToTextPhase.Listening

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

    companion object {
        private const val PERCENT = 100

        /** The key of Speech to text's Groq job: one file is heard at a time. */
        const val TRANSCRIPT_JOB = "transcript"
    }
}
