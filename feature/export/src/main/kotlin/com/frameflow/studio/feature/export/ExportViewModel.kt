package com.frameflow.studio.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.media.probe.offlineAssetIds
import com.frameflow.studio.core.media.render.RenderPlan
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.forHardware
import com.frameflow.studio.core.media.capabilities.usesSoftwareOnly
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.photo.PhotoExportException
import com.frameflow.studio.core.media.photo.PhotoSizeOption
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the Export screen shows. */
internal data class ExportUiState(
    val status: Status = Status.LOADING,
    /** The project's name. */
    val title: String = "",
    /** The video sheet, for a video project. */
    val video: VideoOptions? = null,
    /** The photo sheet, for a photo project. */
    val photo: PhotoOptions? = null,
    /** Shown over the sheet: the export running, whatever it is, or this project's own result. */
    val export: ExportState = ExportState.Idle,
    /** Clips and sounds whose media cannot be read: the file has black and silence in their place. */
    val offlineItems: Int = 0,
) {
    enum class Status {
        LOADING,
        READY,

        /** No clip or photo can be read: nothing would be in the file. */
        NOTHING_TO_EXPORT,

        /** The project, or its photo, cannot be read. */
        UNREADABLE,

        /** No encoder on this device makes any size of this video. */
        NO_ENCODER,
    }
}

/** The video sheet: [choice] and the other values an encoder makes with the rest of it. */
internal data class VideoOptions(
    val choice: VideoExportSettings,
    val resolutions: List<ResolutionPreset>,
    val frameRates: List<Int>,
    val codecs: List<VideoCodec>,
    /** Empty when nothing in the export has sound. */
    val audioKbps: List<Int>,
    /** Each quality's video bitrate in bit/s. */
    val bitrates: Map<ExportQuality, Int>,
    val estimatedBytes: Long,
)

/** The photo sheet. */
internal data class PhotoOptions(
    /** Largest first. */
    val sizes: List<PhotoSizeOption>,
    val size: PhotoSizeOption,
    val format: PhotoFormat,
    /** 50–100; PNG keeps every detail and ignores it. */
    val quality: Int,
    /** The photo is see-through outside its cut-out subject; a JPEG of it shows white there instead. */
    val transparent: Boolean = false,
)

/** What the sheet can be asked; Export itself goes through Android's permissions first. */
internal interface ExportActions {
    fun selectResolution(resolution: ResolutionPreset)
    fun selectFrameRate(frameRate: Int)
    fun selectCodec(codec: VideoCodec)
    fun selectQuality(quality: ExportQuality)
    fun selectAudio(kbps: Int)
    fun selectPhotoSize(option: PhotoSizeOption)
    fun selectPhotoFormat(format: PhotoFormat)
    fun setPhotoQuality(quality: Int)
    fun cancel()
    fun retry()
}

/** The Export screen of one project: its choices, then the export the manager runs. */
@HiltViewModel(assistedFactory = ExportViewModel.Factory::class)
internal class ExportViewModel @AssistedInject constructor(
    @Assisted private val projectId: String,
    private val projects: ProjectRepository,
    private val access: MediaAccess,
    private val locator: MediaLocator,
    private val settings: SettingsRepository,
    private val catalog: EncoderCatalog,
    private val engine: ExportEngine,
    private val exports: ExportController,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel(), ExportActions {

    @AssistedFactory
    interface Factory {
        fun create(projectId: String): ExportViewModel
    }

    /**
     * The loaded project and what it renders, its offline media left as gaps, for the video estimate;
     * [encoders] are the ones this export may use, as Settings' hardware encoding says.
     */
    private class Source(val document: ProjectDocument, val plan: RenderPlan, val encoders: EncoderCatalog)

    private var source: Source? = null
    private val sheet = MutableStateFlow(ExportUiState())

    val uiState: StateFlow<ExportUiState> = combine(sheet, exports.state) { state, export -> state.copy(export = shown(export)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, sheet.value.copy(export = shown(exports.state.value)))

    init {
        viewModelScope.launch { load() }
    }

    override fun selectResolution(resolution: ResolutionPreset) = updateVideo { it.copy(resolution = resolution) }

    override fun selectFrameRate(frameRate: Int) = updateVideo { it.copy(frameRate = frameRate) }

    override fun selectCodec(codec: VideoCodec) = updateVideo { it.copy(codec = codec) }

    override fun selectQuality(quality: ExportQuality) = updateVideo { it.copy(quality = quality) }

    override fun selectAudio(kbps: Int) = updateVideo { it.copy(audioKbps = kbps) }

    override fun selectPhotoSize(option: PhotoSizeOption) = updatePhoto { it.copy(size = option) }

    override fun selectPhotoFormat(format: PhotoFormat) = updatePhoto { it.copy(format = format) }

    override fun setPhotoQuality(quality: Int) = updatePhoto { it.copy(quality = quality.coerceIn(MIN_PHOTO_QUALITY, MAX_PHOTO_QUALITY)) }

    /** Hands the chosen export to the manager; one already running is shown instead. */
    fun export() {
        val state = sheet.value
        val job = when {
            state.status != ExportUiState.Status.READY -> return
            state.video != null -> ExportJob.Video(projectId, state.title, state.video.choice)
            state.photo != null -> ExportJob.Photo(projectId, state.title, state.photo.size.size, state.photo.format, state.photo.quality)
            else -> return
        }
        exports.start(job)
    }

    override fun cancel() = exports.cancel()

    override fun retry() {
        val failed = exports.state.value as? ExportState.Failed ?: return
        if (failed.job.isMine()) exports.start(failed.job)
    }

    /** This project's result was seen: the next Export opens on the choices. */
    override fun onCleared() {
        val export = exports.state.value
        if ((export is ExportState.Done && export.job.isMine()) || (export is ExportState.Failed && export.job.isMine())) exports.dismiss()
    }

    private suspend fun load() {
        val document = try {
            projects.document(projectId)
        } catch (_: ProjectUnavailableException) {
            sheet.update { it.copy(status = ExportUiState.Status.UNREADABLE) }
            return
        }
        val defaults = settings.settings.first()
        sheet.update { it.copy(title = document.name) }
        when (document.type) {
            ProjectType.VIDEO -> loadVideo(document, defaults)
            ProjectType.PHOTO -> loadPhoto(document, defaults)
        }
    }

    private suspend fun loadVideo(document: ProjectDocument, defaults: AppSettings) {
        val offline = withContext(io) { access.offlineAssetIds(document, locator) }
        val encoders = catalog.forHardware(defaults.hardwareEncoding)
        val loaded = Source(document, RenderPlanner.plan(document, offline), encoders).also { source = it }
        val offlineItems = document.timeline.clips.count { it.assetId in offline }
        sheet.update { it.copy(offlineItems = offlineItems) }
        if (VideoChoices.lengthUs(loaded.plan) <= 0) {
            sheet.update { it.copy(status = ExportUiState.Status.NOTHING_TO_EXPORT) }
            return
        }
        val choice = VideoChoices.initial(document.canvas, defaults, encoders)
            ?.copy(softwareEncoders = catalog.usesSoftwareOnly(defaults.hardwareEncoding))
        if (choice == null) {
            sheet.update { it.copy(status = ExportUiState.Status.NO_ENCODER) }
            return
        }
        sheet.update { it.copy(status = ExportUiState.Status.READY, video = videoOptions(loaded, choice)) }
    }

    private suspend fun loadPhoto(document: ProjectDocument, defaults: AppSettings) {
        val spec = PhotoSpec.of(document) { locator.uriOf(it, projectId) }
        if (spec == null) {
            sheet.update { it.copy(status = ExportUiState.Status.NOTHING_TO_EXPORT) }
            return
        }
        val sizes = try {
            engine.photoSizes(spec)
        } catch (_: PhotoExportException) {
            emptyList()
        }
        if (sizes.isEmpty()) {
            sheet.update { it.copy(status = ExportUiState.Status.UNREADABLE) }
            return
        }
        val quality = defaults.photoQuality.coerceIn(MIN_PHOTO_QUALITY, MAX_PHOTO_QUALITY)
        // A cut-out with nothing behind it starts as PNG, which keeps it see-through; it can still be changed.
        val format = if (spec.isTransparent) PhotoFormat.PNG else defaults.photoFormat
        val photo = PhotoOptions(sizes, sizes.first(), format, quality, transparent = spec.isTransparent)
        sheet.update { it.copy(status = ExportUiState.Status.READY, photo = photo) }
    }

    private fun videoOptions(source: Source, choice: VideoExportSettings): VideoOptions {
        val aspect: AspectRatio = source.document.canvas.aspectRatio
        return VideoOptions(
            choice = choice,
            resolutions = VideoChoices.resolutions(aspect, choice, source.encoders),
            frameRates = VideoChoices.frameRates(aspect, choice, source.encoders),
            codecs = VideoChoices.codecs(aspect, choice, source.encoders),
            audioKbps = if (ExportRules.hasSound(source.plan)) ExportRules.AUDIO_KBPS else emptyList(),
            bitrates = VideoChoices.bitrates(choice, source.encoders),
            estimatedBytes = VideoChoices.estimateBytes(source.plan, choice, source.encoders),
        )
    }

    /** Each value the sheet offers makes a valid export with the rest of the choice, so a pick never needs undoing. */
    private fun updateVideo(change: (VideoExportSettings) -> VideoExportSettings) {
        val loaded = source ?: return
        sheet.update { state -> state.video?.let { state.copy(video = videoOptions(loaded, change(it.choice))) } ?: state }
    }

    private fun updatePhoto(change: (PhotoOptions) -> PhotoOptions) {
        sheet.update { state -> state.photo?.let { state.copy(photo = change(it)) } ?: state }
    }

    /** One export at a time: a running one shows whatever it is; a result only on its own project's screen. */
    private fun shown(export: ExportState): ExportState = when (export) {
        is ExportState.Running -> export
        is ExportState.Done -> if (export.job.isMine()) export else ExportState.Idle
        is ExportState.Failed -> if (export.job.isMine()) export else ExportState.Idle
        ExportState.Idle -> export
    }

    private fun ExportJob.isMine(): Boolean = when (this) {
        is ExportJob.Video -> projectId == this@ExportViewModel.projectId
        is ExportJob.Photo -> projectId == this@ExportViewModel.projectId
        is ExportJob.Compress -> false
    }

    private companion object {
        const val MIN_PHOTO_QUALITY = 50
        const val MAX_PHOTO_QUALITY = 100
    }
}
