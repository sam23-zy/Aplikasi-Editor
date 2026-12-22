package com.frameflow.studio.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.capabilities.VideoEncoderCapabilities
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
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
)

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
    formats: Map<ResolutionPreset, List<Int>>,
): SettingsUiState = SettingsUiState(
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
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val languages: LanguageController,
    encoder: VideoEncoderCapabilities,
    @param:IoDispatcher io: CoroutineDispatcher,
) : ViewModel() {

    private val language = MutableStateFlow(languages.current())

    /** Asked once, off the main thread: listing the device's encoders takes a moment. */
    private val formats: Deferred<Map<ResolutionPreset, List<Int>>> =
        viewModelScope.async(io) { encodableFormats(encoder) }

    val uiState: StateFlow<SettingsUiState> = combine(
        settings.settings,
        language,
        flow { emit(formats.await()) },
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
        val rates = formats.await()[resolution].orEmpty()
        val current = settings.settings.first().defaultFrameRate
        if (rates.isNotEmpty() && current !in rates) {
            settings.setDefaultFrameRate(rates.lastOrNull { it <= current } ?: rates.first())
        }
    }

    fun setFrameRate(fps: Int) = save { settings.setDefaultFrameRate(fps) }

    fun setAspect(aspect: AspectChoice) = save { settings.setDefaultAspect(aspect) }

    fun setPhotoDuration(durationMs: Long) = save { settings.setPhotoDurationMs(durationMs) }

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
