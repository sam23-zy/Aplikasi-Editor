package com.frameflow.studio.feature.editor

import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.data.session.SessionTracker
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayer
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.insertClip
import com.frameflow.studio.core.model.removeClip
import com.frameflow.studio.core.model.renamed
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EditorStatus { LOADING, READY, UNAVAILABLE }

/** A clip of the main track, as the clip strip shows it. */
data class ClipUi(
    val id: String,
    val assetId: String,
    val uri: String,
    val kind: MediaKind,
    val durationUs: Long,
    /** Its media can no longer be opened; the preview leaves it out until it is relinked. */
    val offline: Boolean,
    val rotationDegrees: Int = 0,
)

/** The photo of a photo project and the details the workspace lists. */
data class PhotoUi(
    val assetId: String,
    val uri: String,
    val displayName: String,
    /** Upright size, rotation applied. */
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val sizeBytes: Long,
    val dateTakenMillis: Long?,
    val offline: Boolean,
)

data class EditorUiState(
    val status: EditorStatus = EditorStatus.LOADING,
    val projectId: String = "",
    val name: String = "",
    val type: ProjectType = ProjectType.VIDEO,
    val aspect: AspectRatio = AspectRatio.Portrait9x16,
    val frameRate: Int = 30,
    val saveState: SaveState = SaveState.Saved,
    val clips: List<ClipUi> = emptyList(),
    val selectedClipId: String? = null,
    val offlineAssetIds: Set<String> = emptySet(),
    val preview: PreviewState = PreviewState(),
    /** The project had to be recovered from a backup or an earlier version when it was opened. */
    val recovered: Boolean = false,
    val photo: PhotoUi? = null,
    /** Saved versions, newest first; null while they are being read. */
    val history: List<SnapshotInfo>? = null,
) {
    /** A video project with nothing on its timeline. */
    val isEmpty: Boolean get() = status == EditorStatus.READY && type == ProjectType.VIDEO && clips.isEmpty()

    /** Something can be played: at least one clip whose media is available. */
    val canPlay: Boolean get() = clips.any { !it.offline }

    val selectedClip: ClipUi? get() = clips.firstOrNull { it.id == selectedClipId }
}

sealed interface EditorEffect {
    /** A clip was removed; offer to undo it. */
    data class ClipRemoved(val clipId: String) : EditorEffect

    data class ShowMessage(val message: EditorMessage) : EditorEffect
}

sealed interface EditorMessage {
    /** Picked items that could not be added to the project. */
    data class ItemsSkipped(val count: Int) : EditorMessage

    data object VersionRestored : EditorMessage

    data object RestoreFailed : EditorMessage
}

/**
 * The Phase 1 project workspace. Every change goes through the project's [ProjectSession],
 * which saves it; the playhead and the selected clip are saved with the project so it
 * reopens where it was left.
 */
@HiltViewModel(assistedFactory = EditorViewModel.Factory::class)
class EditorViewModel @AssistedInject constructor(
    @Assisted private val route: EditorRoute,
    private val savedState: SavedStateHandle,
    private val repository: ProjectRepository,
    private val tracker: SessionTracker,
    private val access: MediaAccess,
    private val compositions: CompositionFactory,
    private val playerFactory: PreviewPlayerFactory,
    private val clock: Clock,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: EditorRoute): EditorViewModel
    }

    private val _uiState = MutableStateFlow(EditorUiState(projectId = route.projectId))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _effects = Channel<EditorEffect>(Channel.BUFFERED)
    val effects: Flow<EditorEffect> = _effects.receiveAsFlow()

    private val _previewPlayer = MutableStateFlow<PreviewPlayer?>(null)

    /** The preview of a video project; null for photo projects and once the editor has closed. */
    val previewPlayer: StateFlow<PreviewPlayer?> = _previewPlayer.asStateFlow()

    private var session: ProjectSession? = null

    /** Whether each media URI checked so far can be opened. */
    private val readable = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private var pendingUndo: RemovedClip? = null
    private var recordOpened: Job? = null
    private var stopped = false
    private var closed = false

    init {
        viewModelScope.launch { open() }
    }

    fun togglePlay() {
        val player = _previewPlayer.value ?: return
        if (player.state.value.isPlaying) player.pause() else player.play()
    }

    fun seekTo(positionUs: Long) {
        val session = session ?: return
        val player = _previewPlayer.value ?: return
        val document = session.document.value
        val target = positionUs.coerceIn(0, previewLengthUs(document, offlineIds(document, readable.value)))
        player.seekTo(target)
        session.updateEditorState { it.copy(playheadUs = target) }
    }

    /** Selects a clip and moves the preview to its start; null clears the selection. */
    fun selectClip(clipId: String?) {
        val session = session ?: return
        val document = session.document.value
        if (clipId != null && document.timeline.clips.none { it.id == clipId }) return
        session.updateEditorState { it.copy(selectedClipId = clipId) }
        if (clipId == null) return
        previewStartUs(document, offlineIds(document, readable.value), clipId)?.let(::seekTo)
    }

    fun removeClip(clipId: String) {
        val session = session ?: return
        val document = session.document.value
        val clips = document.timeline.mainTrack?.clips.orEmpty()
        val index = clips.indexOfFirst { it.id == clipId }
        if (index < 0) return
        pendingUndo = RemovedClip(clips[index], index, wasSelected = document.editorState.selectedClipId == clipId)
        session.edit { it.removeClip(clipId, clock.nowMillis()) }
        _effects.trySend(EditorEffect.ClipRemoved(clipId))
    }

    /** Puts the last removed clip back where it was. */
    fun undoRemove() {
        val removed = pendingUndo ?: return
        pendingUndo = null
        session?.edit { document ->
            val restored = document.insertClip(removed.clip, removed.index, clock.nowMillis())
            if (removed.wasSelected) {
                restored.withEditorState(restored.editorState.copy(selectedClipId = removed.clip.id))
            } else {
                restored
            }
        }
    }

    fun rename(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        session?.edit { it.renamed(trimmed, clock.nowMillis()) }
    }

    /** Reads the saved versions into [EditorUiState.history]. */
    fun loadHistory() {
        _uiState.update { it.copy(history = null) }
        viewModelScope.launch {
            val versions = try {
                repository.history(route.projectId)
            } catch (_: IOException) {
                emptyList()
            }
            _uiState.update { it.copy(history = versions) }
        }
    }

    /** Makes a saved version current. The state it replaces is kept as a version first. */
    fun restoreVersion(fileName: String) {
        val session = session ?: return
        viewModelScope.launch {
            val message = try {
                session.restoreSnapshot(fileName)
                EditorMessage.VersionRestored
            } catch (_: IOException) {
                EditorMessage.RestoreFailed
            } catch (_: IllegalArgumentException) {
                EditorMessage.RestoreFailed
            }
            _effects.send(EditorEffect.ShowMessage(message))
        }
    }

    /** Media was added from the gallery; [skipped] items could not be. */
    fun onMediaAdded(skipped: Int) {
        if (skipped > 0) _effects.trySend(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(skipped)))
    }

    fun retrySave() {
        val session = session ?: return
        viewModelScope.launch { session.flush() }
    }

    fun dismissRecovered() {
        _uiState.update { it.copy(recovered = false) }
    }

    /** The workspace is visible again: media may have been deleted or its access revoked meanwhile. */
    fun onStart() {
        if (!stopped) return
        stopped = false
        val session = session ?: return
        viewModelScope.launch { check(session.document.value.assets.mapTo(mutableSetOf()) { it.uri }, recheck = true) }
    }

    /** The workspace left the screen: pause and save now. */
    fun onStop() {
        stopped = true
        val session = session ?: return
        _previewPlayer.value?.pause()
        keepPlayhead(session)
        viewModelScope.launch { session.flush() }
    }

    /** Leaves the project: everything is saved and the editor is no longer recorded as open. */
    fun close() {
        if (closed) return
        closed = true
        val session = session
        if (session != null) keepPlayhead(session)
        _previewPlayer.value?.release()
        _previewPlayer.value = null
        if (session == null) return
        session.close()
        val opened = recordOpened
        appScope.launch {
            opened?.join()
            session.awaitClosed()
            tracker.onEditorClosed()
        }
    }

    override fun onCleared() {
        close()
    }

    private suspend fun open() {
        val opened = try {
            repository.openSession(route.projectId, viewModelScope)
        } catch (_: ProjectUnavailableException) {
            null
        } catch (_: IOException) {
            null
        }
        if (opened == null) {
            _uiState.update { it.copy(status = EditorStatus.UNAVAILABLE) }
            return
        }
        if (closed) {
            opened.close()
            return
        }
        session = opened
        recordOpened = appScope.launch { tracker.onEditorOpened(route.projectId) }
        val player = if (opened.document.value.type == ProjectType.VIDEO) playerFactory.create() else null
        _previewPlayer.value = player
        _uiState.update { it.copy(recovered = opened.recovered != null) }
        reportImportSkipped()

        viewModelScope.launch {
            opened.saveState.collect { saveState -> _uiState.update { it.copy(saveState = saveState) } }
        }
        viewModelScope.launch {
            opened.document
                .map { document -> document.assets.mapTo(mutableSetOf()) { it.uri } }
                .distinctUntilChanged()
                .collect { uris -> check(uris, recheck = false) }
        }
        viewModelScope.launch {
            combine(opened.document, readable, ::Pair).collect { (document, readable) -> publish(document, readable) }
        }
        if (player != null) {
            viewModelScope.launch { player.state.collect { onPreviewState(opened, it) } }
            viewModelScope.launch {
                combine(opened.document, readable, ::playable)
                    .filterNotNull()
                    .distinctUntilChanged()
                    .collect { load(player, opened, it.offline) }
            }
        }
    }

    private fun reportImportSkipped() {
        if (route.importSkipped <= 0 || savedState.get<Boolean>(KEY_SKIPPED_REPORTED) == true) return
        savedState[KEY_SKIPPED_REPORTED] = true
        _effects.trySend(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(route.importSkipped)))
    }

    /** Checks the URIs not checked yet, or all of them when [recheck] is set. */
    private suspend fun check(uris: Set<String>, recheck: Boolean) {
        val pending = if (recheck) uris else uris - readable.value.keys
        if (pending.isEmpty()) return
        val results = coroutineScope {
            pending.map { uri -> async { uri to access.isReadable(uri) } }.awaitAll()
        }
        readable.update { it + results }
    }

    private fun publish(document: ProjectDocument, readable: Map<String, Boolean>) {
        val offline = offlineIds(document, readable)
        val clips = document.timeline.mainTrack?.clips.orEmpty().mapNotNull { clip ->
            val asset = document.asset(clip.assetId) ?: return@mapNotNull null
            ClipUi(
                id = clip.id,
                assetId = asset.id,
                uri = asset.uri,
                kind = asset.kind,
                durationUs = clip.durationUs,
                offline = asset.id in offline,
                rotationDegrees = asset.rotationDegrees,
            )
        }
        val photo = if (document.type == ProjectType.PHOTO) {
            document.assets.firstOrNull { it.kind == MediaKind.IMAGE }?.let { it.toPhotoUi(offline = it.id in offline) }
        } else {
            null
        }
        _uiState.update { state ->
            state.copy(
                status = EditorStatus.READY,
                name = document.name,
                type = document.type,
                aspect = document.canvas.aspectRatio,
                frameRate = document.canvas.frameRate,
                // Keep the same instances when nothing changed, so the strip is not redrawn on every playhead tick.
                clips = if (clips == state.clips) state.clips else clips,
                selectedClipId = document.editorState.selectedClipId,
                offlineAssetIds = if (offline == state.offlineAssetIds) state.offlineAssetIds else offline,
                photo = photo,
            )
        }
    }

    private fun onPreviewState(session: ProjectSession, preview: PreviewState) {
        _uiState.update { it.copy(preview = preview) }
        // Only a ready player knows where it is; before that it reports zero.
        if (preview.ready && preview.positionUs != session.document.value.editorState.playheadUs) {
            session.updateEditorState { it.copy(playheadUs = preview.positionUs) }
        }
    }

    private fun keepPlayhead(session: ProjectSession) {
        val preview = _previewPlayer.value?.state?.value ?: return
        if (preview.ready) session.updateEditorState { it.copy(playheadUs = preview.positionUs) }
    }

    /** Hands the player the project as it is now, starting from the saved playhead. */
    @OptIn(UnstableApi::class)
    private fun load(player: PreviewPlayer, session: ProjectSession, offline: Set<String>) {
        val document = session.document.value
        val composition = compositions.build(document, offline)
        val startUs = document.editorState.playheadUs.coerceIn(0, previewLengthUs(document, offline))
        player.setComposition(composition, if (composition == null) 0 else startUs)
    }

    /** What the preview depends on; null until every asset's availability is known. */
    private fun playable(document: ProjectDocument, readable: Map<String, Boolean>): Playable? {
        if (document.assets.any { it.uri !in readable }) return null
        return Playable(document.timeline, document.assets, document.canvas, offlineIds(document, readable))
    }

    private data class Playable(
        val timeline: Timeline,
        val assets: List<MediaAsset>,
        val canvas: Canvas,
        val offline: Set<String>,
    )

    private data class RemovedClip(val clip: Clip, val index: Int, val wasSelected: Boolean)

    private companion object {
        const val KEY_SKIPPED_REPORTED = "import_skipped_reported"
    }
}

private fun offlineIds(document: ProjectDocument, readable: Map<String, Boolean>): Set<String> =
    document.assets.filter { readable[it.uri] == false }.mapTo(mutableSetOf()) { it.id }

/** The clips the preview plays, in order: offline media and missing assets are left out. */
private fun playedClips(document: ProjectDocument, offline: Set<String>): List<Clip> =
    document.timeline.mainTrack?.clips.orEmpty()
        .sortedBy { it.startUs }
        .filter { clip ->
            val asset = document.asset(clip.assetId)
            asset != null && asset.isVisual && asset.id !in offline
        }

private fun previewLengthUs(document: ProjectDocument, offline: Set<String>): Long =
    playedClips(document, offline).sumOf { it.durationUs }

/** Where [clipId] starts in the preview; null when the preview leaves it out. */
private fun previewStartUs(document: ProjectDocument, offline: Set<String>, clipId: String): Long? {
    var start = 0L
    for (clip in playedClips(document, offline)) {
        if (clip.id == clipId) return start
        start += clip.durationUs
    }
    return null
}

private fun MediaAsset.toPhotoUi(offline: Boolean) = PhotoUi(
    assetId = id,
    uri = uri,
    displayName = displayName,
    width = displayWidth,
    height = displayHeight,
    rotationDegrees = rotationDegrees,
    sizeBytes = sizeBytes,
    dateTakenMillis = dateTakenMillis,
    offline = offline,
)
