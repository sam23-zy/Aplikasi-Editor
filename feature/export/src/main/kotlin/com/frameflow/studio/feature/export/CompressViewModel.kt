package com.frameflow.studio.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.forHardware
import com.frameflow.studio.core.media.capabilities.usesSoftwareOnly
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.CanvasRules
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the Compress screen shows. */
internal data class CompressUiState(
    val status: Status = Status.LOADING,
    /** The video as it is now. */
    val video: SourceVideo? = null,
    val options: CompressOptions? = null,
    /** Shown over the choices: the export running, whatever it is, or this video's own result. */
    val export: ExportState = ExportState.Idle,
) {
    enum class Status {
        LOADING,
        READY,

        /** The file cannot be read as a video: it is gone, it is not a video, or it has no picture or length. */
        UNREADABLE,

        /** Its short side is below 480p, the smallest size Compress makes. */
        TOO_SMALL,

        /** No encoder on this device makes any size of it. */
        NO_ENCODER,
    }
}

/**
 * The picked video: its name, its frame the way it is shown (turned upright), its length, its file
 * size and its average bitrate in bit/s (0 when its size is not known).
 */
internal data class SourceVideo(
    val name: String,
    val width: Int,
    val height: Int,
    val durationUs: Long,
    val sizeBytes: Long,
    val bitrate: Int,
)

/** The Compress choices: [choice] and the other values an encoder makes with the rest of it. */
internal data class CompressOptions(
    val choice: VideoExportSettings,
    /** No larger than the video itself, smallest first. */
    val resolutions: List<ResolutionPreset>,
    val codecs: List<VideoCodec>,
    /** Each quality's video bitrate in bit/s, never above the video's own. */
    val bitrates: Map<ExportQuality, Int>,
    val estimatedBytes: Long,
)

/** What the Compress choices can be asked; Compress itself goes through Android's permissions first. */
internal interface CompressActions {
    fun selectResolution(resolution: ResolutionPreset)
    fun selectCodec(codec: VideoCodec)
    fun selectQuality(quality: ExportQuality)
    fun cancel()
    fun retry()
}

/**
 * Compress for the video at [uri]: a smaller copy, made by the export manager without a project
 * and saved as "<name> compressed.mp4". The copy keeps every frame, is never larger in size or
 * resolution than the video, and the video itself is left as it is.
 */
@HiltViewModel(assistedFactory = CompressViewModel.Factory::class)
internal class CompressViewModel @AssistedInject constructor(
    @Assisted private val uri: String,
    private val probe: MediaProbe,
    private val settings: SettingsRepository,
    private val catalog: EncoderCatalog,
    private val exports: ExportController,
) : ViewModel(), CompressActions {

    @AssistedFactory
    interface Factory {
        fun create(uri: String): CompressViewModel
    }

    private var asset: MediaAsset? = null

    /** The encoders this copy may use, as Settings' hardware encoding says; read with the video. */
    private var encoders: EncoderCatalog = catalog
    private val sheet = MutableStateFlow(CompressUiState())

    val uiState: StateFlow<CompressUiState> = combine(sheet, exports.state) { state, export -> state.copy(export = shown(export)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, sheet.value.copy(export = shown(exports.state.value)))

    init {
        viewModelScope.launch { load() }
    }

    override fun selectResolution(resolution: ResolutionPreset) = update { it.copy(resolution = resolution) }

    override fun selectCodec(codec: VideoCodec) = update { it.copy(codec = codec) }

    override fun selectQuality(quality: ExportQuality) = update { it.copy(quality = quality) }

    /** Hands the compressed copy to the export manager; one already running is shown instead. */
    fun compress() {
        val state = sheet.value
        if (state.status != CompressUiState.Status.READY) return
        val video = state.video ?: return
        val options = state.options ?: return
        exports.start(ExportJob.Compress(uri, video.name, options.choice))
    }

    override fun cancel() = exports.cancel()

    override fun retry() {
        val failed = exports.state.value as? ExportState.Failed ?: return
        if (failed.job.isMine()) exports.start(failed.job)
    }

    /** This video's result was seen: Compress opens on the choices next time. */
    override fun onCleared() {
        val export = exports.state.value
        if ((export is ExportState.Done && export.job.isMine()) || (export is ExportState.Failed && export.job.isMine())) exports.dismiss()
    }

    private suspend fun load() {
        val probed = probe.probe(uri, null).getOrNull()
        if (probed == null || probed.kind != MediaKind.VIDEO || probed.durationUs <= 0 || probed.displayWidth <= 0 || probed.displayHeight <= 0) {
            sheet.update { it.copy(status = CompressUiState.Status.UNREADABLE) }
            return
        }
        asset = probed
        val video = SourceVideo(
            name = probed.displayName,
            width = probed.displayWidth,
            height = probed.displayHeight,
            durationUs = probed.durationUs,
            sizeBytes = probed.sizeBytes,
            bitrate = averageBitrate(probed),
        )
        sheet.update { it.copy(video = video) }
        if (shortSide(probed) < ResolutionPreset.entries.minOf { it.shortSidePx }) {
            sheet.update { it.copy(status = CompressUiState.Status.TOO_SMALL) }
            return
        }
        val defaults = settings.settings.first()
        encoders = catalog.forHardware(defaults.hardwareEncoding)
        val choice = initial(probed, defaults)
        if (choice == null) {
            sheet.update { it.copy(status = CompressUiState.Status.NO_ENCODER) }
            return
        }
        sheet.update { it.copy(status = CompressUiState.Status.READY, options = options(probed, choice)) }
    }

    /**
     * Where the choices start: the video's own frame rate (the nearest export rate that keeps every
     * frame), at the largest size made no larger than the video, in the codec from Settings unless
     * H.264 makes a larger size; a lower rate only when nothing is made at the video's own.
     */
    private fun initial(video: MediaAsset, defaults: AppSettings): VideoExportSettings? {
        val codecs = listOf(defaults.exportCodec, VideoCodec.H264).distinct().filter(encoders::has)
        for (rate in ExportRules.FRAME_RATES.filter { it <= frameRateFor(video) }.sortedDescending()) {
            val best = codecs
                .mapNotNull { codec -> resolutions(video, rate, codec).lastOrNull()?.let { codec to it } }
                .maxByOrNull { (_, resolution) -> resolution.shortSidePx }
                ?: continue
            return VideoExportSettings(
                best.second,
                rate,
                best.first,
                defaults.exportQuality,
                AUDIO_KBPS,
                maxVideoBps = cap(video),
                softwareEncoders = catalog.usesSoftwareOnly(defaults.hardwareEncoding),
            )
        }
        return null
    }

    private fun options(video: MediaAsset, choice: VideoExportSettings): CompressOptions = CompressOptions(
        choice = choice,
        resolutions = resolutions(video, choice.frameRate, choice.codec),
        codecs = VideoCodec.entries.filter { codec -> encoders.has(codec) && choice.resolution in resolutions(video, choice.frameRate, codec) },
        bitrates = VideoChoices.bitrates(choice, encoders),
        estimatedBytes = ExportRules.estimateBytes(video.durationUs, ExportRules.videoBitrate(choice, encoders), audioBps(video)),
    )

    /** Each value offered makes a valid copy with the rest of the choice, so a pick never needs undoing. */
    private fun update(change: (VideoExportSettings) -> VideoExportSettings) {
        val video = asset ?: return
        sheet.update { state -> state.options?.let { state.copy(options = options(video, change(it.choice))) } ?: state }
    }

    private fun resolutions(video: MediaAsset, rate: Int, codec: VideoCodec): List<ResolutionPreset> =
        ExportRules.resolutions(CanvasRules.photoAspect(video), rate, codec, encoders, maxShortSide = shortSide(video))

    /** One export at a time: a running one shows whatever it is; a result only on its own video's screen. */
    private fun shown(export: ExportState): ExportState = when (export) {
        is ExportState.Running -> export
        is ExportState.Done -> if (export.job.isMine()) export else ExportState.Idle
        is ExportState.Failed -> if (export.job.isMine()) export else ExportState.Idle
        ExportState.Idle -> export
    }

    private fun ExportJob.isMine(): Boolean = this is ExportJob.Compress && uri == this@CompressViewModel.uri

    private companion object {
        /** AAC for a smaller copy: clear stereo sound, and less of it than the export sheet starts at. */
        const val AUDIO_KBPS = 128
        const val BITS_PER_KILOBIT = 1000
        const val BITS_PER_BYTE = 8
        const val MICROS_PER_SECOND = 1_000_000L
        const val UNKNOWN_FRAME_RATE = 30

        fun shortSide(video: MediaAsset): Int = min(video.displayWidth, video.displayHeight)

        fun audioBps(video: MediaAsset): Int = if (video.hasAudio) AUDIO_KBPS * BITS_PER_KILOBIT else 0

        /** The whole file's average bitrate in bit/s, 0 when its size is not known. */
        fun averageBitrate(video: MediaAsset): Int =
            if (video.sizeBytes <= 0) 0 else (video.sizeBytes * BITS_PER_BYTE * MICROS_PER_SECOND / video.durationUs).toInt()

        /** The video bitrate that keeps the copy no larger than the video: its average, less the new sound. Null when unknown. */
        fun cap(video: MediaAsset): Int? = (averageBitrate(video) - audioBps(video)).takeIf { averageBitrate(video) > 0 && it > 0 }

        /**
         * The lowest export rate that keeps every frame of the video (29.97 fps → 30, 15 → 24), and the
         * highest there is for faster footage, which is thinned to it.
         */
        fun frameRateFor(video: MediaAsset): Int {
            val rate = video.frameRate?.takeIf { it > 0f } ?: return UNKNOWN_FRAME_RATE
            return ExportRules.FRAME_RATES.firstOrNull { it + FRAME_RATE_TOLERANCE >= rate } ?: ExportRules.FRAME_RATES.max()
        }

        /** 29.97 fps counts as 30. */
        const val FRAME_RATE_TOLERANCE = 0.5f
    }
}
