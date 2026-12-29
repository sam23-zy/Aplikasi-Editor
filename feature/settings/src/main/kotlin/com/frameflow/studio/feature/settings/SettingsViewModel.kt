package com.frameflow.studio.feature.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.VideoEncoderCapabilities
import com.frameflow.studio.core.media.capabilities.forHardware
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.VideoCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    /** False until the saved settings have been read. */
    val loaded: Boolean = false,
    val theme: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val resolution: ResolutionPreset = ResolutionPreset.P1080,
    /** Resolutions this device can encode. */
    val resolutions: List<ResolutionPreset> = emptyList(),
    val frameRate: Int = 30,
    /** Frame rates this device can encode at [resolution]. */
    val frameRates: List<Int> = emptyList(),
    val aspect: AspectChoice = AspectChoice.AUTO,
    val photoDurationMs: Long = 3_000,
    /** The codec exports start with; H.264 when the device cannot make the saved one. */
    val exportCodec: VideoCodec = VideoCodec.H264,
    /** Codecs this device can encode: H.264, and H.265 when it has an encoder for it. */
    val exportCodecs: List<VideoCodec> = listOf(VideoCodec.H264),
    val exportQuality: ExportQuality = ExportQuality.RECOMMENDED,
    val photoFormat: PhotoFormat = PhotoFormat.JPEG,
    val photoQuality: Int = 92,
    val hardwareEncoding: Boolean = true,
    /** Whether the hardware encoding switch is offered: only with both a hardware and a software H.264 encoder. */
    val showsHardwareEncoding: Boolean = false,
    /** Whether this app may show notifications, as Android's settings say. */
    val notificationsOn: Boolean = true,
)

/**
 * What this device's encoders can make: frame rates by resolution, and codecs, both with every
 * encoder and, for when hardware encoding is off, with the ones exports may then use; and whether
 * it has a hardware and a software H.264 encoder to choose between.
 */
internal data class DeviceFormats(
    val frameRates: Map<ResolutionPreset, List<Int>>,
    val codecs: List<VideoCodec>,
    val softwareCodecs: List<VideoCodec> = codecs,
    val bothKinds: Boolean = false,
)

/** H.264 always, as every export can fall back to it; H.265 only when the device has an encoder. */
internal fun exportCodecs(catalog: EncoderCatalog): List<VideoCodec> =
    listOf(VideoCodec.H264) + listOf(VideoCodec.H265).filter(catalog::has)

/** For each resolution, the frame rates the device can encode, checked on a 16:9 frame. */
internal fun encodableFormats(encoder: VideoEncoderCapabilities): Map<ResolutionPreset, List<Int>> =
    ResolutionPreset.entries.associateWith { preset ->
        val frame = Canvas(AspectRatio.Landscape16x9, preset, frameRate = 30)
        AppSettings.FRAME_RATES.filter { encoder.supports(frame.outputWidth, frame.outputHeight, it) }
    }

/**
 * Settings as shown. Only what the device can encode is offered; when it reports nothing, only
 * the current choice is, so nothing unverified is promised.
 */
internal fun settingsState(
    settings: AppSettings,
    language: AppLanguage,
    device: DeviceFormats,
    notificationsOn: Boolean,
): SettingsUiState {
    val formats = device.frameRates
    val codecs = if (settings.hardwareEncoding) device.codecs else device.softwareCodecs
    return SettingsUiState(
        loaded = true,
        theme = settings.themeMode,
        language = language,
        resolution = settings.defaultResolution,
        resolutions = ResolutionPreset.entries.filter { formats[it].orEmpty().isNotEmpty() }
            .ifEmpty { listOf(settings.defaultResolution) },
        frameRate = settings.defaultFrameRate,
        frameRates = formats[settings.defaultResolution].orEmpty().ifEmpty { listOf(settings.defaultFrameRate) },
        aspect = settings.defaultAspect,
        photoDurationMs = settings.photoDurationMs,
        exportCodec = settings.exportCodec.takeIf { it in codecs } ?: VideoCodec.H264,
        exportCodecs = codecs,
        exportQuality = settings.exportQuality,
        photoFormat = settings.photoFormat,
        photoQuality = settings.photoQuality,
        hardwareEncoding = settings.hardwareEncoding,
        showsHardwareEncoding = device.bothKinds,
        notificationsOn = notificationsOn,
    )
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val languages: LanguageController,
    encoder: VideoEncoderCapabilities,
    catalog: EncoderCatalog,
    private val notifications: AppNotifications,
    @IoDispatcher io: CoroutineDispatcher,
) : ViewModel() {

    private val language = MutableStateFlow(languages.current())

    private val notificationsOn = MutableStateFlow(notifications.enabled())

    /** Asked once, off the main thread: listing the device's encoders takes a moment. */
    private val device: Deferred<DeviceFormats> = viewModelScope.async(io) {
        DeviceFormats(
            frameRates = encodableFormats(encoder),
            codecs = exportCodecs(catalog),
            softwareCodecs = exportCodecs(catalog.forHardware(enabled = false)),
            bothKinds = catalog.hasBothKinds(VideoCodec.H264),
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        settings.settings,
        language,
        flow { emit(device.await()) },
        notificationsOn,
        ::settingsState,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SettingsUiState())

    private val saveFailureChannel = Channel<Unit>(Channel.BUFFERED)

    /** Emits when a choice could not be saved (storage full); the saved choice stays. */
    val saveFailures: Flow<Unit> = saveFailureChannel.receiveAsFlow()

    fun setTheme(mode: ThemeMode) = save { settings.setTheme(mode) }

    /** Applies [choice] to the whole app; the screen comes back in that language. */
    fun setLanguage(choice: AppLanguage) {
        if (choice == language.value) return
        languages.apply(choice)
        language.value = languages.current()
    }

    /** Reads the language again, as it can also be changed in Android's own settings. */
    fun refreshLanguage() {
        language.value = languages.current()
    }

    /**
     * Saves [resolution]; when the device cannot encode it at the current frame rate, the frame
     * rate drops to the highest it can.
     */
    fun setResolution(resolution: ResolutionPreset) = save {
        settings.setDefaultResolution(resolution)
        val rates = device.await().frameRates[resolution].orEmpty()
        val current = settings.settings.first().defaultFrameRate
        if (rates.isNotEmpty() && current !in rates) {
            settings.setDefaultFrameRate(rates.lastOrNull { it <= current } ?: rates.first())
        }
    }

    fun setFrameRate(fps: Int) = save { settings.setDefaultFrameRate(fps) }

    fun setAspect(aspect: AspectChoice) = save { settings.setDefaultAspect(aspect) }

    fun setPhotoDuration(durationMs: Long) = save { settings.setPhotoDurationMs(durationMs) }

    fun setExportCodec(codec: VideoCodec) = save { settings.setExportCodec(codec) }

    fun setExportQuality(quality: ExportQuality) = save { settings.setExportQuality(quality) }

    fun setPhotoFormat(format: PhotoFormat) = save { settings.setPhotoFormat(format) }

    fun setPhotoQuality(quality: Int) = save { settings.setPhotoQuality(quality) }

    fun setHardwareEncoding(on: Boolean) = save { settings.setHardwareEncoding(on) }

    /** Reads again whether notifications are on: they change only in Android's settings, away from this screen. */
    fun refreshNotifications() {
        notificationsOn.value = notifications.enabled()
    }

    /** Android's page for this app's notifications. */
    fun notificationSettings(): Intent = notifications.settingsIntent()

    private fun save(change: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                change()
            } catch (_: IOException) {
                saveFailureChannel.send(Unit)
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
