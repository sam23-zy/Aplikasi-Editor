package com.frameflow.studio.feature.aistudio.generate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudStart
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.cloud.generate.MusicMaker
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The words for the music and how long it runs; whether a Stability AI key is saved; whether the
 * screen asks before sending; the `"music"` job, while it runs or while its music waits to be
 * saved; whether that music is playing; whether a save is under way; and whether the last music
 * was saved, to say where it went.
 */
data class MusicUiState(
    val prompt: String = "",
    val seconds: Int = DEFAULT_SECONDS,
    val key: KeyState = KeyState.NOT_SET,
    val consent: Boolean = false,
    val job: CloudJob? = null,
    val playing: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    /** What was sent for the music being made or made, for its report; null on a screen opened after it was asked for. */
    val sent: ReportSubject? = null,
) {
    /**
     * Words to send, a saved key, and no job: neither one running nor music not yet saved or
     * discarded, which a new one would put in its place.
     */
    val canMake: Boolean get() = prompt.isNotBlank() && key == KeyState.SAVED && job == null && !saving

    /**
     * What a report of the music made names: what was sent for it, or, on a screen opened after it
     * was asked for, the job's title as its words; null with no music made.
     */
    val report: ReportSubject?
        get() = job?.takeIf { it.result != null }?.let { sent ?: subject(it.title) }

    private companion object {
        const val DEFAULT_SECONDS = 30
    }
}

/** A report's subject for music made by Stable Audio 2.5 from [words]. */
private fun subject(words: String) = ReportSubject(ReportFeature.MUSIC, AiProviderId.STABILITY.displayName, "Stable Audio 2.5", words)

/**
 * Music generation: music from words, made by Stable Audio 2.5 with the person's own key, as the
 * app-wide job `"music"`, which goes on with the screen closed. Its music can be heard here,
 * then saved into Music/FRAMEFLOW, where the music picker finds it, or discarded.
 */
@HiltViewModel
class MusicViewModel @Inject constructor(
    private val jobs: CloudJobs,
    private val maker: MusicMaker,
    private val keys: KeyVault,
    private val gate: CloudGate,
    private val saver: ResultSaver,
    previews: AudioPreviewFactory,
    private val clock: Clock,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MusicUiState())
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private val _messages = Channel<GenerateMessage>(Channel.BUFFERED)
    val messages: Flow<GenerateMessage> = _messages.receiveAsFlow()

    private val preview = previews.create()

    /** The jobs that failed or were stopped and have been told about, by id: each is told once. */
    private val told = HashSet<String>()

    init {
        viewModelScope.launch {
            // A key saved in Settings while the screen is open lets music be made.
            keys.states.map { it[AiProviderId.STABILITY] ?: KeyState.NOT_SET }.distinctUntilChanged().collect { key ->
                _uiState.update { it.copy(key = key) }
            }
        }
        viewModelScope.launch { preview.playing.collect { uri -> _uiState.update { it.copy(playing = uri != null) } } }
        viewModelScope.launch { jobs.job(MUSIC_JOB).collect(::onJob) }
    }

    /** The words for the music, cut at [CloudRules.PROMPT_MAX_LENGTH]. */
    fun setPrompt(text: String) = _uiState.update { it.copy(prompt = text.take(CloudRules.PROMPT_MAX_LENGTH)) }

    /** How long the music runs, kept within [CloudRules.MUSIC_SECONDS]. */
    fun setSeconds(seconds: Int) = _uiState.update { it.copy(seconds = seconds.coerceIn(CloudRules.MUSIC_SECONDS)) }

    /**
     * Sends the words and the length to Stability AI as job `"music"`, once the person allows
     * sending there; any other refusal (the monthly limit, a key that cannot be read) says why and
     * sends nothing.
     */
    fun make() {
        val state = _uiState.value
        if (!state.canMake) return
        val prompt = state.prompt.trim()
        val seconds = state.seconds
        // The job outlives the screen: it holds the maker, not the view model.
        val maker = maker
        _uiState.update { it.copy(saved = false, sent = subject(prompt)) }
        viewModelScope.launch {
            val started = jobs.start(MUSIC_JOB, CloudJobKind.MUSIC, AiProviderId.STABILITY, title = GeneratedNames.title(prompt)) {
                maker.make(prompt, seconds, this)
            }
            if (started is CloudStart.Blocked) {
                if (started.error == CloudError.NeedsConsent) {
                    _uiState.update { it.copy(consent = true) }
                } else {
                    _messages.send(GenerateMessage.Failed(started.error, AiProviderId.STABILITY))
                }
            }
        }
    }

    /** The person allowed sending to Stability AI: the music is asked for. */
    fun allow() {
        if (!_uiState.value.consent) return
        _uiState.update { it.copy(consent = false) }
        viewModelScope.launch {
            try {
                gate.allow(AiProviderId.STABILITY)
            } catch (_: IOException) {
                // Not kept: making asks again rather than sending without it.
            }
            make()
        }
    }

    /** The person did not allow sending: nothing is sent. */
    fun refuse() = _uiState.update { it.copy(consent = false) }

    /** Stops waiting for the music; Stability AI may still count the request. */
    fun cancel() {
        val job = _uiState.value.job ?: return
        if (job.state is CloudJobState.Running) jobs.cancel(job.id)
    }

    /** Plays the music made, from its start. */
    fun play() {
        val (_, result) = waitingResult() ?: return
        preview.play(result.file.toURI().toString())
    }

    /** Stops the music playing. */
    fun stop() = preview.stop()

    /** Copies the music into Music/FRAMEFLOW, then lets the job and its file go. */
    fun save() {
        val (job, result) = waitingResult() ?: return
        // Its file goes once it is saved: it is not left playing.
        preview.stop()
        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            // The copy finishes even if the screen closes first.
            val saved = appScope.async {
                val name = GeneratedNames.of(SAVED_AS, MP3, clock.nowMillis())
                val uri = saver.save(result.file, name, result.mimeType, SavedKind.AUDIO)
                if (uri != null) jobs.dismiss(job.id)
                uri != null
            }.await()
            _uiState.update { it.copy(saving = false, saved = saved) }
            if (!saved) _messages.send(GenerateMessage.SaveFailed)
        }
    }

    /** Lets the music go without saving it: its file is deleted. */
    fun discard() {
        val (job, _) = waitingResult() ?: return
        preview.stop()
        _uiState.update { it.copy(job = null) }
        appScope.launch { jobs.dismiss(job.id) }
    }

    override fun onCleared() {
        preview.release()
    }

    /** The job whose music waits to be dealt with, and the music; null while none waits or a save runs. */
    private fun waitingResult(): Pair<CloudJob, CloudOutput.FileResult>? {
        val state = _uiState.value
        if (state.saving) return null
        val job = state.job ?: return null
        val result = job.result ?: return null
        return job to result
    }

    /** Shows job `"music"` while it runs and while its music waits; a failure or a stop is told once, then let go. */
    private fun onJob(job: CloudJob?) {
        if (job == null) {
            _uiState.update { it.copy(job = null) }
            return
        }
        when (val state = job.state) {
            is CloudJobState.Running -> _uiState.update { it.copy(job = job) }
            is CloudJobState.Done -> if (state.output is CloudOutput.FileResult) {
                _uiState.update { it.copy(job = job) }
            } else {
                letGo(job, GenerateMessage.Failed(CloudError.UnexpectedAnswer, job.provider))
            }
            is CloudJobState.Failed -> letGo(job, GenerateMessage.Failed(state.error, job.provider))
            CloudJobState.Cancelled -> letGo(job, GenerateMessage.Stopped(job.provider))
        }
    }

    private fun letGo(job: CloudJob, message: GenerateMessage) {
        if (told.add(job.id)) _messages.trySend(message)
        _uiState.update { it.copy(job = null) }
        appScope.launch { jobs.dismiss(job.id) }
    }

    companion object {
        /** The key of Music generation's job: one piece is made at a time. */
        const val MUSIC_JOB = "music"

        private const val SAVED_AS = "music"
        private const val MP3 = "mp3"
    }
}
