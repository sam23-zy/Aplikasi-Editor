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
import com.frameflow.studio.core.ai.cloud.generate.ImageMaker
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.importing.ImportItem
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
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
 * The words, shape, style and what to leave out of the picture; whether a Stability AI key is
 * saved; whether the screen asks before sending; the `"image"` job, while it runs or while its
 * picture waits to be saved; and whether a save is under way.
 */
data class ImageUiState(
    val prompt: String = "",
    val aspect: ImageAspect = ImageAspect.SQUARE,
    val negative: String = "",
    val style: ImageStyle? = null,
    val key: KeyState = KeyState.NOT_SET,
    val consent: Boolean = false,
    val job: CloudJob? = null,
    val saving: Boolean = false,
    /** What was sent for the picture being made or made, for its report; null on a screen opened after it was asked for. */
    val sent: ReportSubject? = null,
) {
    /**
     * Words to send, a saved key, and no job: neither one running nor a picture not yet saved or
     * discarded, which a new one would put in its place.
     */
    val canMake: Boolean get() = prompt.isNotBlank() && key == KeyState.SAVED && job == null && !saving

    /**
     * What a report of the picture made names: what was sent for it, or, on a screen opened after
     * it was asked for, the job's title as its words; null with no picture made.
     */
    val report: ReportSubject?
        get() = job?.takeIf { it.result != null }?.let { sent ?: imageSubject(it.title) }
}

/** A report's subject for a picture made by Stable Image Core from [words]. */
private fun imageSubject(words: String) = ReportSubject(ReportFeature.IMAGE, AiProviderId.STABILITY.displayName, "Stable Image Core", words)

/**
 * Image generation: a picture from words, made by Stable Image Core with the person's own key, as
 * the app-wide job `"image"`, which goes on with the screen closed. Its picture is shown when the
 * screen is next open, to save into Pictures/FRAMEFLOW, open as a photo project, or discard.
 */
@HiltViewModel
class ImageViewModel @Inject constructor(
    private val jobs: CloudJobs,
    private val maker: ImageMaker,
    private val keys: KeyVault,
    private val gate: CloudGate,
    private val saver: ResultSaver,
    private val importer: ImportMediaUseCase,
    private val clock: Clock,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ImageUiState())
    val uiState: StateFlow<ImageUiState> = _uiState.asStateFlow()

    private val _messages = Channel<GenerateMessage>(Channel.BUFFERED)
    val messages: Flow<GenerateMessage> = _messages.receiveAsFlow()

    /** The jobs that failed or were stopped and have been told about, by id: each is told once. */
    private val told = HashSet<String>()

    init {
        viewModelScope.launch {
            // A key saved in Settings while the screen is open lets a picture be made.
            keys.states.map { it[AiProviderId.STABILITY] ?: KeyState.NOT_SET }.distinctUntilChanged().collect { key ->
                _uiState.update { it.copy(key = key) }
            }
        }
        viewModelScope.launch { jobs.job(IMAGE_JOB).collect(::onJob) }
    }

    /** The words for the picture, cut at [CloudRules.PROMPT_MAX_LENGTH]. */
    fun setPrompt(text: String) = _uiState.update { it.copy(prompt = text.take(CloudRules.PROMPT_MAX_LENGTH)) }

    fun setAspect(aspect: ImageAspect) = _uiState.update { it.copy(aspect = aspect) }

    /** What to leave out of the picture, cut at [CloudRules.PROMPT_MAX_LENGTH]. */
    fun setNegative(text: String) = _uiState.update { it.copy(negative = text.take(CloudRules.PROMPT_MAX_LENGTH)) }

    /** The style preset; none when null. */
    fun setStyle(style: ImageStyle?) = _uiState.update { it.copy(style = style) }

    /**
     * Sends the words to Stability AI as job `"image"`, once the person allows sending there; any
     * other refusal (the monthly limit, a key that cannot be read) says why and sends nothing.
     */
    fun make() {
        val state = _uiState.value
        if (!state.canMake) return
        val prompt = state.prompt.trim()
        val negative = state.negative.trim().ifEmpty { null }
        val aspect = state.aspect
        val style = state.style
        // The job outlives the screen: it holds the maker, not the view model.
        val maker = maker
        _uiState.update { it.copy(sent = imageSubject(prompt)) }
        viewModelScope.launch {
            val started = jobs.start(IMAGE_JOB, CloudJobKind.IMAGE, AiProviderId.STABILITY, title = GeneratedNames.title(prompt)) {
                maker.make(prompt, aspect, negative, style, this)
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

    /** The person allowed sending to Stability AI: the picture is asked for. */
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

    /** Stops waiting for the picture; Stability AI may still count the request. */
    fun cancel() {
        val job = _uiState.value.job ?: return
        if (job.state is CloudJobState.Running) jobs.cancel(job.id)
    }

    /** Copies the picture into Pictures/FRAMEFLOW, then lets the job and its file go. */
    fun save() {
        val (job, result) = waitingResult() ?: return
        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            // The copy finishes even if the screen closes first.
            val saved = appScope.async { saveToPictures(job, result) }.await()
            _uiState.update { it.copy(saving = false) }
            _messages.send(if (saved != null) GenerateMessage.Saved else GenerateMessage.SaveFailed)
        }
    }

    /** Saves the picture as [save] does, then makes a photo project of the saved copy, to open. */
    fun openAsProject() {
        val (job, result) = waitingResult() ?: return
        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            val opened = appScope.async {
                val uri = saveToPictures(job, result) ?: return@async null
                // Saved, even when no project can be made of it: the picture is in Pictures.
                Opened(projectOf(uri))
            }.await()
            _uiState.update { it.copy(saving = false) }
            val projectId = opened?.projectId
            _messages.send(
                when {
                    opened == null -> GenerateMessage.SaveFailed
                    projectId == null -> GenerateMessage.Saved
                    else -> GenerateMessage.OpenProject(projectId)
                },
            )
        }
    }

    /** Lets the picture go without saving it: its file is deleted. */
    fun discard() {
        val (job, _) = waitingResult() ?: return
        _uiState.update { it.copy(job = null) }
        appScope.launch { jobs.dismiss(job.id) }
    }

    /** The job whose picture waits to be dealt with, and the picture; null while none waits or a save runs. */
    private fun waitingResult(): Pair<CloudJob, CloudOutput.FileResult>? {
        val state = _uiState.value
        if (state.saving) return null
        val job = state.job ?: return null
        val result = job.result ?: return null
        return job to result
    }

    /** The saved copy's uri, once the job and its file in the results folder are let go; null when it could not be saved. */
    private suspend fun saveToPictures(job: CloudJob, result: CloudOutput.FileResult): String? {
        val name = GeneratedNames.of(SAVED_AS, PNG, clock.nowMillis())
        val uri = saver.save(result.file, name, result.mimeType, SavedKind.PHOTO) ?: return null
        jobs.dismiss(job.id)
        return uri
    }

    /** A photo project of the picture at [uri], or null when none could be made of it. */
    private suspend fun projectOf(uri: String): String? = try {
        importer.createProject(ProjectType.PHOTO, listOf(ImportItem(uri))).projectId
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Shows job `"image"` while it runs and while its picture waits; a failure or a stop is told once, then let go. */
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

    /** What [openAsProject] did once the picture was saved: the project made of it, if one could be. */
    private data class Opened(val projectId: String?)

    companion object {
        /** The key of Image generation's job: one picture is made at a time. */
        const val IMAGE_JOB = "image"

        private const val SAVED_AS = "image"
        private const val PNG = "png"
    }
}
