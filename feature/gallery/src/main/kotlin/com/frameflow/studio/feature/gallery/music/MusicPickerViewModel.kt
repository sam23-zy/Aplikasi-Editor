package com.frameflow.studio.feature.gallery.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.audio.AudioPreview
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.store.AudioStoreSource
import com.frameflow.studio.core.media.store.DeviceAudio
import com.frameflow.studio.feature.gallery.MediaAccessLevel
import com.frameflow.studio.core.model.OwnedMedia
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The music picker's tabs: the phone's own music, and the built-in library. */
enum class MusicTab { PHONE, LIBRARY }

data class MusicPickerUiState(
    /** Null until the screen has checked the permission. */
    val access: MediaAccessLevel? = null,
    /** True once the library has been read. */
    val loaded: Boolean = false,
    /** The device's sounds, newest first. */
    val tracks: List<DeviceAudio> = emptyList(),
    val query: String = "",
    /** The sound being previewed. */
    val playingUri: String? = null,
    val tab: MusicTab = MusicTab.PHONE,
    /** The library track whose file is being made, for a preview or a pick. */
    val preparing: MusicTrack? = null,
    /** The library track the preview plays. */
    val playingTrack: MusicTrack? = null,
    /** The library track whose file could not be made; its row says so until a track is tried again. */
    val failedTrack: MusicTrack? = null,
) {
    /** The built-in music, in the library's order. */
    val library: List<MusicTrack> get() = MusicTrack.entries

    /** The tracks whose title or artist contains the query, ignoring case. */
    val shown: List<DeviceAudio> by lazy(LazyThreadSafetyMode.NONE) {
        val words = query.trim()
        if (words.isEmpty()) {
            tracks
        } else {
            tracks.filter { it.title.contains(words, ignoreCase = true) || it.artist?.contains(words, ignoreCase = true) == true }
        }
    }
}

sealed interface MusicPickerEffect {
    /** A library track was picked and its file made: [uri] is `ff-music:<id>`, [name] its title. */
    data class Picked(val uri: String, val name: String) : MusicPickerEffect
}

@HiltViewModel
class MusicPickerViewModel @Inject constructor(
    private val source: AudioStoreSource,
    private val previews: AudioPreviewFactory,
    private val music: MusicLibrary,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MusicPickerUiState())
    val uiState: StateFlow<MusicPickerUiState> = _uiState.asStateFlow()

    private val _effects = Channel<MusicPickerEffect>(Channel.BUFFERED)
    val effects: Flow<MusicPickerEffect> = _effects.receiveAsFlow()

    /** A library track being made to preview; leaving the picker cancels it, so nothing plays unseen. */
    private var previewJob: Job? = null

    /** A library track being made for a pick, which goes on when the picker is left. */
    private var pickJob: Job? = null

    /** The library tracks by the file URI the preview plays them from. */
    private val libraryUris = mutableMapOf<String, MusicTrack>()

    private val access = MutableStateFlow<MediaAccessLevel?>(null)

    /** Made on the first preview, so a picker never played from holds no player. */
    private var preview: AudioPreview? = null

    init {
        viewModelScope.launch {
            access.filterNotNull().collectLatest { level ->
                if (level.canRead) {
                    merge(flowOf(Unit), source.changes()).collectLatest {
                        val tracks = source.query()
                        _uiState.update { it.copy(tracks = tracks, loaded = true) }
                    }
                } else {
                    preview?.stop()
                    _uiState.update { it.copy(tracks = emptyList(), loaded = false) }
                }
            }
        }
    }

    /** The screen reports what it may read, on start and whenever it comes back to the front. */
    fun onAccessChanged(level: MediaAccessLevel) {
        _uiState.update { it.copy(access = level) }
        access.value = level
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    /** Plays [track], or stops it when it is the one playing. */
    fun togglePreview(track: DeviceAudio) {
        if (_uiState.value.playingUri == track.uri) {
            preview?.stop()
        } else {
            previewJob?.cancel()
            previewPlayer().play(track.uri)
        }
    }

    /** Switching tabs stops what plays. */
    fun selectTab(tab: MusicTab) {
        if (tab == _uiState.value.tab) return
        stopPreview()
        _uiState.update { it.copy(tab = tab) }
    }

    /**
     * Plays library [track], making its file first when this is its first use; tapped again while
     * it plays or is being made, it stops.
     */
    fun toggleLibraryPreview(track: MusicTrack) {
        if (pickJob?.isActive == true) return
        val state = _uiState.value
        val stopping = state.playingTrack == track || state.preparing == track
        stopPreview()
        if (stopping) return
        previewJob = viewModelScope.launch {
            val file = made(track) ?: return@launch
            val uri = file.toURI().toString()
            libraryUris[uri] = track
            previewPlayer().play(uri)
        }
    }

    /** Picks library [track] once its file is made, so whatever takes it plays it at once. */
    fun pickLibrary(track: MusicTrack) {
        if (pickJob?.isActive == true) return
        stopPreview()
        pickJob = viewModelScope.launch {
            made(track) ?: return@launch
            _effects.send(MusicPickerEffect.Picked(OwnedMedia.musicUri(track.id), track.title))
        }
    }

    /** The screen goes to the background, opens the file picker, or a track was picked. */
    fun onLeave() {
        stopPreview()
    }

    override fun onCleared() {
        preview?.release()
        preview = null
    }

    private fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        preview?.stop()
    }

    /** [track]'s file; its row says it is being made, and says so when it cannot be, returning null. */
    private suspend fun made(track: MusicTrack): File? {
        // A file already made is there at once, so its row does not flicker.
        val ready = music.isReady(track)
        _uiState.update { it.copy(preparing = if (ready) null else track, failedTrack = null) }
        return try {
            music.ensure(track)
        } catch (_: IOException) {
            _uiState.update { it.copy(failedTrack = track) }
            null
        } finally {
            _uiState.update { if (it.preparing == track) it.copy(preparing = null) else it }
        }
    }

    private fun previewPlayer(): AudioPreview = preview ?: previews.create().also { created ->
        preview = created
        viewModelScope.launch {
            created.playing.collect { uri -> _uiState.update { it.copy(playingUri = uri, playingTrack = uri?.let(libraryUris::get)) } }
        }
    }
}
