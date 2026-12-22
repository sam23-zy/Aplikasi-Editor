package com.frameflow.studio.feature.gallery.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.media.audio.AudioPreview
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.media.store.AudioStoreSource
import com.frameflow.studio.core.media.store.DeviceAudio
import com.frameflow.studio.feature.gallery.MediaAccessLevel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
) {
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

@HiltViewModel
class MusicPickerViewModel @Inject constructor(
    private val source: AudioStoreSource,
    private val previews: AudioPreviewFactory,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MusicPickerUiState())
    val uiState: StateFlow<MusicPickerUiState> = _uiState.asStateFlow()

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
            previewPlayer().play(track.uri)
        }
    }

    /** The screen goes to the background, opens the file picker, or a track was picked. */
    fun onLeave() {
        preview?.stop()
    }

    override fun onCleared() {
        preview?.release()
        preview = null
    }

    private fun previewPlayer(): AudioPreview = preview ?: previews.create().also { created ->
        preview = created
        viewModelScope.launch {
            created.playing.collect { uri -> _uiState.update { it.copy(playingUri = uri) } }
        }
    }
}
