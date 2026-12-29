package com.frameflow.studio.feature.aistudio.generate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudStart
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.cloud.VeoModel
import com.frameflow.studio.core.ai.cloud.VeoModelStore
import com.frameflow.studio.core.ai.cloud.VeoModels
import com.frameflow.studio.core.ai.cloud.generate.VideoMaker
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.importing.ImportItem
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.VideoAspect
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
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
 * Photo to video ([fromPhoto]) or video generation: the photo to start from, the words, the shape
 * and the length; the Veo models listed and the one picked ([choice], null for the newest);
 * whether a Gemini API key is saved; whether the screen asks before sending; whether the video is
 * being started; the `"video"` job, while it runs or while its video waits to be saved; and
 * whether a save is under way.
 */
data class VideoUiState(
    val fromPhoto: Boolean = false,
    val prompt: String = "",
    val photoUri: String? = null,
    val aspect: VideoAspect = VideoAspect.WIDE,
    val seconds: Int = CloudRules.VIDEO_SECONDS.last(),
    val models: List<VeoModel> = emptyList(),
    val choice: String? = null,
    val loadingModels: Boolean = false,
    val pickingModel: Boolean = false,
    val key: KeyState = KeyState.NOT_SET,
    val consent: Boolean = false,
    val starting: Boolean = false,
    val job: CloudJob? = null,
    val saving: Boolean = false,
    /** What was sent for the video being made or made, for its report; null on a screen opened after it was asked for. */
    val sent: ReportSubject? = null,
) {
    /**
     * Words to send, the photo when the video starts from one, a saved key, and no job: neither one
     * starting or running, nor a video not yet saved or discarded, which a new one would replace.
     */
    val canMake: Boolean
        get() = prompt.isNotBlank() && (!fromPhoto || photoUri != null) && key == KeyState.SAVED &&
            job == null && !starting && !saving

    /** The newest of the models listed, which is used unless another is picked; null until they are read. */
    val newest: VeoModel? get() = VeoModels.newest(models)

    /**
     * What a report of the video made names: what was sent for it, or, on a screen opened after it
     * was asked for, "Veo" and the job's title as its words; null with no video made.
     */
    val report: ReportSubject?
        get() = job?.takeIf { it.result != null }?.let { sent ?: ReportSubject(feature, AiProviderId.GEMINI.displayName, "Veo", it.title) }

    /** Photo to video or video generation, as a report names it. */
    val feature: ReportFeature get() = if (fromPhoto) ReportFeature.PHOTO_TO_VIDEO else ReportFeature.VIDEO

    /** The name a person sees for model [name]: as listed, or without its "models/" prefix when it is not. */
    fun modelName(name: String): String = models.firstOrNull { it.name == name }?.displayName ?: name.removePrefix(MODELS_PREFIX)

    private companion object {
        const val MODELS_PREFIX = "models/"
    }
}

/**
 * Photo to video and video generation: a 4, 6 or 8 second clip made by Veo with the person's own
 * Gemini API key, as the app-wide job `"video"`, which goes on with the screen closed and is
 * picked up again after the app is closed. Its video is shown when the screen is next open, to
 * save into Movies/FRAMEFLOW, open as a video project, or discard.
 */
@HiltViewModel(assistedFactory = VideoViewModel.Factory::class)
class VideoViewModel @AssistedInject constructor(
    @Assisted fromPhoto: Boolean,
    private val jobs: CloudJobs,
    private val maker: VideoMaker,
    private val store: VeoModelStore,
    private val keys: KeyVault,
    private val gate: CloudGate,
    private val saver: ResultSaver,
    private val importer: ImportMediaUseCase,
    private val clock: Clock,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val _uiState = MutableStateFlow(VideoUiState(fromPhoto = fromPhoto))
    val uiState: StateFlow<VideoUiState> = _uiState.asStateFlow()

    private val _messages = Channel<GenerateMessage>(Channel.BUFFERED)
    val messages: Flow<GenerateMessage> = _messages.receiveAsFlow()

    /** The jobs that failed or were stopped and have been told about, by id: each is told once. */
    private val told = HashSet<String>()

    /** What the person asked for when the consent dialog opened: done once they allow sending. */
    private var afterConsent: (() -> Unit)? = null

    init {
        viewModelScope.launch {
            // A key saved in Settings while the screen is open lets a video be made.
            keys.states.map { it[AiProviderId.GEMINI] ?: KeyState.NOT_SET }.distinctUntilChanged().collect { key ->
                _uiState.update { it.copy(key = key) }
            }
        }
        viewModelScope.launch { store.choice.collect { choice -> _uiState.update { it.copy(choice = choice) } } }
        viewModelScope.launch { jobs.job(VIDEO_JOB).collect(::onJob) }
    }

    /** The words for the video, cut at [CloudRules.PROMPT_MAX_LENGTH]. */
    fun setPrompt(text: String) = _uiState.update { it.copy(prompt = text.take(CloudRules.PROMPT_MAX_LENGTH)) }

    /** The photo the video starts from; null (the picker closed without one) keeps the photo chosen before. */
    fun choosePhoto(uri: String?) {
        if (uri != null) _uiState.update { it.copy(photoUri = uri) }
    }

    fun setAspect(aspect: VideoAspect) = _uiState.update { it.copy(aspect = aspect) }

    /** The length: 4, 6 or 8 seconds ([CloudRules.VIDEO_SECONDS]); anything else is ignored. */
    fun setSeconds(seconds: Int) {
        if (seconds in CloudRules.VIDEO_SECONDS) _uiState.update { it.copy(seconds = seconds) }
    }

    /** Shows the models to pick from, reading the list first when it is not read yet. */
    fun openModels() {
        val state = _uiState.value
        if (state.key != KeyState.SAVED || state.loadingModels || state.pickingModel) return
        if (state.models.isNotEmpty()) {
            _uiState.update { it.copy(pickingModel = true) }
            return
        }
        viewModelScope.launch {
            if (readModels(then = ::openModels) != null) _uiState.update { it.copy(pickingModel = true) }
        }
    }

    fun closeModels() = _uiState.update { it.copy(pickingModel = false) }

    /** Picks [model] for the videos made from now on, kept for next time; null goes back to the newest. */
    fun chooseModel(model: VeoModel?) {
        _uiState.update { it.copy(pickingModel = false, choice = model?.name) }
        appScope.launch { keepChoice(model?.name) }
    }

    /**
     * Sends the words (and the photo) to the Gemini API as job `"video"`, with the model picked or
     * else the newest listed, once the person allows sending there; any other refusal says why and
     * sends nothing.
     */
    fun make() {
        val state = _uiState.value
        if (!state.canMake) return
        _uiState.update { it.copy(starting = true) }
        val prompt = state.prompt.trim()
        val photo = state.photoUri.takeIf { state.fromPhoto }
        val aspect = state.aspect
        val seconds = state.seconds
        // The job outlives the screen: it holds the maker, not the view model.
        val maker = maker
        viewModelScope.launch {
            try {
                val model = state.choice ?: newestModel() ?: return@launch
                _uiState.update { it.copy(sent = ReportSubject(state.feature, AiProviderId.GEMINI.displayName, it.modelName(model), prompt)) }
                val started = jobs.start(VIDEO_JOB, CloudJobKind.VIDEO, AiProviderId.GEMINI, title = GeneratedNames.title(prompt)) {
                    maker.make(model, prompt, photo, aspect, seconds, this)
                }
                if (started is CloudStart.Blocked) refused(started.error, then = ::make)
            } finally {
                _uiState.update { it.copy(starting = false) }
            }
        }
    }

    /** The person allowed sending to the Gemini API: what they asked for goes ahead. */
    fun allow() {
        if (!_uiState.value.consent) return
        val next = afterConsent
        afterConsent = null
        _uiState.update { it.copy(consent = false) }
        viewModelScope.launch {
            try {
                gate.allow(AiProviderId.GEMINI)
            } catch (_: IOException) {
                // Not kept: the next request asks again rather than sending without it.
            }
            next?.invoke()
        }
    }

    /** The person did not allow sending: nothing is sent. */
    fun refuse() {
        afterConsent = null
        _uiState.update { it.copy(consent = false) }
    }

    /** Stops waiting for the video; the Gemini API may still count the request. */
    fun cancel() {
        val job = _uiState.value.job ?: return
        if (job.state is CloudJobState.Running) jobs.cancel(job.id)
    }

    /** Copies the video into Movies/FRAMEFLOW, then lets the job and its file go. */
    fun save() {
        val (job, result) = waitingResult() ?: return
        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            // The copy finishes even if the screen closes first.
            val saved = appScope.async { saveToMovies(job, result) }.await()
            _uiState.update { it.copy(saving = false) }
            _messages.send(if (saved != null) GenerateMessage.Saved else GenerateMessage.SaveFailed)
        }
    }

    /** Saves the video as [save] does, then makes a video project of the saved copy, to open. */
    fun openAsProject() {
        val (job, result) = waitingResult() ?: return
        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            val opened = appScope.async {
                val uri = saveToMovies(job, result) ?: return@async null
                // Saved, even when no project can be made of it: the video is in Movies.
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

    /** Lets the video go without saving it: its file is deleted. */
    fun discard() {
        val (job, _) = waitingResult() ?: return
        _uiState.update { it.copy(job = null) }
        appScope.launch { jobs.dismiss(job.id) }
    }

    /** The newest model listed, reading the list when needed; null after saying why there is none. */
    private suspend fun newestModel(): String? {
        val models = readModels(then = ::make) ?: return null
        val newest = VeoModels.newest(models)
        if (newest == null) _messages.send(GenerateMessage.NoModel)
        return newest?.name
    }

    /**
     * The models that make video, as listed now; null when they cannot be read, after asking
     * before sending (then [then] once allowed) or saying why. A pick that is no longer listed is
     * forgotten.
     */
    private suspend fun readModels(then: () -> Unit): List<VeoModel>? {
        _uiState.update { it.copy(loadingModels = true) }
        val read = try {
            maker.models()
        } finally {
            _uiState.update { it.copy(loadingModels = false) }
        }
        return when (read) {
            is CloudOutcome.Ok -> {
                val models = read.value
                val choice = _uiState.value.choice
                val gone = choice != null && models.isNotEmpty() && models.none { it.name == choice }
                _uiState.update { it.copy(models = models, choice = if (gone) null else it.choice) }
                if (gone) appScope.launch { keepChoice(null) }
                models
            }
            is CloudOutcome.Failed -> {
                refused(read.error, then)
                null
            }
        }
    }

    /** Asks before sending when [error] is the missing consent, then does [then] once allowed; else says why. */
    private suspend fun refused(error: CloudError, then: () -> Unit) {
        if (error == CloudError.NeedsConsent) {
            afterConsent = then
            _uiState.update { it.copy(consent = true) }
        } else {
            _messages.send(GenerateMessage.Failed(error, AiProviderId.GEMINI))
        }
    }

    private suspend fun keepChoice(name: String?) {
        try {
            store.choose(name)
        } catch (_: IOException) {
            // Not kept: the pick holds while the screen is open.
        }
    }

    /** The job whose video waits to be dealt with, and the video; null while none waits or a save runs. */
    private fun waitingResult(): Pair<CloudJob, CloudOutput.FileResult>? {
        val state = _uiState.value
        if (state.saving) return null
        val job = state.job ?: return null
        val result = job.result ?: return null
        return job to result
    }

    /** The saved copy's uri, once the job and its file in the results folder are let go; null when it could not be saved. */
    private suspend fun saveToMovies(job: CloudJob, result: CloudOutput.FileResult): String? {
        val name = GeneratedNames.of(SAVED_AS, MP4, clock.nowMillis())
        val uri = saver.save(result.file, name, result.mimeType, SavedKind.VIDEO) ?: return null
        jobs.dismiss(job.id)
        return uri
    }

    /** A video project of the video at [uri], or null when none could be made of it. */
    private suspend fun projectOf(uri: String): String? = try {
        importer.createProject(ProjectType.VIDEO, listOf(ImportItem(uri))).projectId
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Shows job `"video"` while it runs and while its video waits; a failure or a stop is told once, then let go. */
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

    /** What [openAsProject] did once the video was saved: the project made of it, if one could be. */
    private data class Opened(val projectId: String?)

    @AssistedFactory
    interface Factory {
        fun create(fromPhoto: Boolean): VideoViewModel
    }

    companion object {
        /** The key of the video job: one video is made at a time, from a photo or from words. */
        const val VIDEO_JOB = "video"

        private const val SAVED_AS = "video"
        private const val MP4 = "mp4"
    }
}
