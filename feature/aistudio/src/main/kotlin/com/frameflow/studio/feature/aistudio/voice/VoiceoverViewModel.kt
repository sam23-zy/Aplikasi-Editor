package com.frameflow.studio.feature.aistudio.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceMaker
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.voice.VoiceChoice
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.ApplicationScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * The phone's offline [voices] (null while they are being found), the voice to start on,
 * [voiceId], whether a preview is [speaking], and whether a save to Music is under way.
 */
data class VoiceoverUiState(
    val voices: VoiceList? = null,
    val voiceId: String? = null,
    val speaking: Boolean = false,
    val saving: Boolean = false,
)

/** What a save to Music says once it is over. */
sealed interface VoiceoverMessage {
    data object SavedToMusic : VoiceoverMessage

    data object SaveFailed : VoiceoverMessage
}

/**
 * Voiceover: words spoken by one of the phone's offline voices, heard first, then saved as a WAV
 * file into Music/FRAMEFLOW. Nothing leaves the phone.
 */
@HiltViewModel
class VoiceoverViewModel @Inject constructor(
    private val voices: VoiceMaker,
    private val locales: AppLocales,
    private val music: MusicFolder,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val _uiState = MutableStateFlow(VoiceoverUiState())
    val uiState: StateFlow<VoiceoverUiState> = _uiState.asStateFlow()

    private val _messages = Channel<VoiceoverMessage>(Channel.BUFFERED)
    val messages: Flow<VoiceoverMessage> = _messages.receiveAsFlow()

    private var loading: Job? = null
    private var preview: Job? = null
    private var saving: Deferred<Boolean>? = null

    init {
        loadVoices()
    }

    /** Finds the phone's voices again, as on return from Android's voice settings; the voice chosen stays while it is there. */
    fun loadVoices() {
        loading?.cancel()
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val found = voices.voices()
            if (loading !== coroutineContext.job) return@launch
            loading = null
            _uiState.update { state ->
                val kept = state.voiceId?.takeIf { id -> found.voices.any { it.id == id } }
                state.copy(voices = found, voiceId = kept ?: VoiceChoice.default(found.voices, locales.appLanguage, locales.phone)?.id)
            }
        }
        loading = job
        job.start()
    }

    /** Speaks [text] with [voiceId] at [speed] and [pitch], to hear it; nothing is saved. */
    fun previewVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) {
        // The engine writes one thing at a time: a save under way is not cut short.
        if (_uiState.value.saving) return
        val request = requestOf(text, voiceId, speed, pitch) ?: return
        stopVoiceover()
        _uiState.update { it.copy(voiceId = voiceId, speaking = true) }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                voices.speak(request)
            } finally {
                if (preview === coroutineContext.job) {
                    preview = null
                    _uiState.update { it.copy(speaking = false) }
                }
            }
        }
        preview = job
        job.start()
    }

    /** Stops the preview being spoken. */
    fun stopVoiceover() {
        val job = preview ?: return
        preview = null
        job.cancel()
        voices.stop()
        _uiState.update { it.copy(speaking = false) }
    }

    /**
     * Speaks [text] with [voiceId] at [speed] and [pitch] into a WAV file, saved into Music/FRAMEFLOW
     * and named by its first words; says whether it was.
     */
    fun saveToMusic(text: String, voiceId: String, speed: Float, pitch: Float) {
        if (_uiState.value.saving) return
        val request = requestOf(text, voiceId, speed, pitch) ?: return
        stopVoiceover()
        _uiState.update { it.copy(voiceId = voiceId, saving = true) }
        val name = voiceoverFileName(text)
        // The file is finished and saved even if the screen closes first.
        val save = appScope.async {
            val file = music.newCacheFile()
            try {
                voices.toFile(request, file) && music.save(file, name)
            } finally {
                file.delete()
            }
        }
        saving = save
        viewModelScope.launch {
            val saved = save.await()
            _uiState.update { it.copy(saving = false) }
            _messages.send(if (saved) VoiceoverMessage.SavedToMusic else VoiceoverMessage.SaveFailed)
        }
    }

    override fun onCleared() {
        stopVoiceover()
        // A save still being written keeps the engine until it is done.
        val pending = saving?.takeIf { it.isActive }
        if (pending == null) {
            voices.release()
        } else {
            appScope.launch {
                pending.join()
                voices.release()
            }
        }
    }

    /** What can be spoken: some words, within the limit, in one of the phone's voices. */
    private fun requestOf(text: String, voiceId: String, speed: Float, pitch: Float): VoiceRequest? {
        val offered = _uiState.value.voices?.voices ?: return null
        if (offered.none { it.id == voiceId }) return null
        return VoiceRequest(text, voiceId, speed, pitch).takeIf { it.isValid }
    }
}

/** The words' first few, as a file name: what folders cannot hold becomes a space. */
internal fun voiceoverFileName(text: String): String {
    val title = VoiceChoice.title(text).removeSuffix("…")
    val safe = title.replace(NOT_IN_FILE_NAMES, " ").replace(SPACES, " ").trim()
    return safe.ifEmpty { FALLBACK_NAME } + ".wav"
}

private val NOT_IN_FILE_NAMES = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
private val SPACES = Regex("\\s+")

/** For words that leave nothing a file name can hold. */
private const val FALLBACK_NAME = "Voiceover"
