package com.frameflow.studio.feature.editor

import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.data.looks.LutImport
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.data.session.SessionTracker
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.media.color.LookPictureSource
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.media.photo.PhotoPreviewFactory
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayer
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.basePhoto
import com.frameflow.studio.core.model.canSplit
import com.frameflow.studio.core.model.duplicateClip
import com.frameflow.studio.core.model.moveClip
import com.frameflow.studio.core.model.moveImageLayer
import com.frameflow.studio.core.model.removeClip
import com.frameflow.studio.core.model.removeImageLayer
import com.frameflow.studio.core.model.renamed
import com.frameflow.studio.core.model.setCanvasAspect
import com.frameflow.studio.core.model.setClipGrade
import com.frameflow.studio.core.model.setClipSpeed
import com.frameflow.studio.core.model.setClipTransform
import com.frameflow.studio.core.model.setClipVolume
import com.frameflow.studio.core.model.setPhotoGrade
import com.frameflow.studio.core.model.setPhotoTransform
import com.frameflow.studio.core.model.splitClip
import com.frameflow.studio.core.model.trimClip
import com.frameflow.studio.core.model.updateImageLayer
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.color.LookPicture
import com.frameflow.studio.feature.editor.color.LookShelf
import com.frameflow.studio.feature.editor.color.LooksUi
import com.frameflow.studio.feature.editor.crop.stillFrameTimeUs
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.photo.PhotoCoverRenderer
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditorStatus { LOADING, READY, UNAVAILABLE }

/** A clip of the main track with its media, as the timeline shows it. */
data class ClipUi(
    val clip: Clip,
    val asset: MediaAsset,
    /** Its media can no longer be opened; the preview leaves it out until it is relinked. */
    val offline: Boolean,
) {
    val id: String get() = clip.id
    val assetId: String get() = asset.id
    val uri: String get() = asset.uri
    val kind: MediaKind get() = asset.kind
    val startUs: Long get() = clip.startUs
    val durationUs: Long get() = clip.durationUs
    val rotationDegrees: Int get() = asset.rotationDegrees

    /** A video with a sound track: the only clips whose volume can change. */
    val hasSound: Boolean get() = asset.kind == MediaKind.VIDEO && asset.hasAudio
}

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

/** A layer of a photo project with its image, as the Layers panel lists it. */
data class LayerUi(val layer: ImageLayer, val asset: MediaAsset, val offline: Boolean) {
    val id: String get() = layer.id
}

/** What the photo editor shows and edits. */
data class PhotoEditorUi(
    /** What the canvas draws; null while the photo cannot be opened. */
    val spec: PhotoSpec?,
    val edit: PhotoEdit,
    val selectedLayerId: String?,
    /** Bottom to top, each with its image. */
    val layers: List<LayerUi>,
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
    /** The photo editor of a photo project; null for video projects. */
    val photoEditor: PhotoEditorUi? = null,
    /** Saved versions, newest first; null while they are being read. */
    val history: List<SnapshotInfo>? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Split can cut the selected clip, or else the clip under the playhead, at the playhead. */
    val canSplit: Boolean = false,
    /** The open panel; null shows the tools. */
    val tool: EditorTool? = null,
    /** Where the playhead is on the timeline, offline clips included. */
    val playheadUs: Long = 0,
    /** Length of the timeline. */
    val durationUs: Long = 0,
    /** Saved timeline zoom; 0 until the person zooms, and the timeline then fits the project. */
    val timelineDpPerSecond: Float = 0f,
    /** The photo length set in Settings, for the Duration panel's Reset. */
    val defaultPhotoDurationUs: Long = AppSettings().photoDurationUs,
    /** The user's looks and presets for the Filters panel, with its thumbnails while it is open. */
    val looks: LooksUi = LooksUi(),
) {
    /** A video project with nothing on its timeline. */
    val isEmpty: Boolean get() = status == EditorStatus.READY && type == ProjectType.VIDEO && clips.isEmpty()

    /** Something can be played: at least one clip whose media is available. */
    val canPlay: Boolean get() = clips.any { !it.offline }

    /** A video with clips or a photo project with its photo: something the Export screen can work with. */
    val canExport: Boolean
        get() = status == EditorStatus.READY && when (type) {
            ProjectType.VIDEO -> clips.isNotEmpty()
            ProjectType.PHOTO -> photo != null
        }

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

    /** The picked `.cube` file is not a look this app can use. */
    data class LutRefused(val reason: InvalidLutException.Reason) : EditorMessage

    data object LutsFull : EditorMessage

    data object LutUnreadable : EditorMessage

    /** The picked file is not named `.cube`. */
    data object NotALut : EditorMessage

    data object PresetsFull : EditorMessage
}

/**
 * The project workspace. Every content change goes through [applyEdit], which keeps it as an
 * undo step, and then through the project's [ProjectSession], which saves it; the playhead, the
 * selected clip and the timeline zoom are saved with the project so it reopens where it was left.
 *
 * The playhead is in timeline time. The preview leaves out clips whose media is offline, so the
 * player's own position is converted both ways ([previewTimeOf], [timelineTimeOf]).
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
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
    private val photoPreviews: PhotoPreviewFactory,
    private val covers: PhotoCoverRenderer,
    private val looks: LookLibrary,
    pictures: LookPictureSource,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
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

    private val _photoPreview = MutableStateFlow<PhotoPreview?>(null)

    /** The picture of a photo project; null for video projects and once the editor has closed. */
    val photoPreview: StateFlow<PhotoPreview?> = _photoPreview.asStateFlow()

    /** The photo layer with a frame on the canvas; not part of the project. */
    private val selectedLayer = MutableStateFlow<String?>(null)

    /** The layers there were as the gallery opened to add more; kept only until it returns. */
    private var layersBeforeAdding: Set<String>? = null

    /** What the project's cover shows: the photo as it was opened, then as last rendered. */
    private var coverSpec: PhotoSpec? = null

    private val shelf = LookShelf(viewModelScope, looks, pictures, compute)

    private var session: ProjectSession? = null

    /** Whether each media URI checked so far can be opened. */
    private val readable = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val history = EditHistory()

    /**
     * The document whose content [history] accounts for. A document arriving with other content
     * was changed elsewhere (media added or relinked from the gallery), which becomes an undo step.
     */
    private var seen: ProjectDocument? = null
    private var panel: OpenPanel? = null
    private var scrubbing = false
    private var recordOpened: Job? = null
    private var stopped = false
    private var closed = false

    init {
        viewModelScope.launch { open() }
        viewModelScope.launch { shelf.state.collect { shelved -> _uiState.update { it.copy(looks = shelved) } } }
        viewModelScope.launch {
            settings.settings.map { it.photoDurationUs }.distinctUntilChanged().collect { durationUs ->
                _uiState.update { it.copy(defaultPhotoDurationUs = durationUs) }
            }
        }
    }

    fun togglePlay() {
        val player = _previewPlayer.value ?: return
        if (player.state.value.isPlaying) player.pause() else player.play()
    }

    /** Moves the playhead to [positionUs] on the timeline and shows that point in the preview. */
    fun seekTo(positionUs: Long) {
        val session = session ?: return
        val document = session.document.value
        val target = positionUs.coerceIn(0, document.durationUs)
        session.updateEditorState { it.copy(playheadUs = target) }
        _previewPlayer.value?.seekTo(previewTimeOf(target, document, offlineIds(document, readable.value)))
    }

    /** The timeline is being dragged: playback pauses and the preview follows the finger. */
    fun scrubTo(positionUs: Long) {
        scrubbing = true
        _previewPlayer.value?.let { player -> if (player.state.value.isPlaying) player.pause() }
        seekTo(positionUs)
    }

    /** The drag ended; the playhead follows the player again. */
    fun endScrub() {
        scrubbing = false
    }

    /** Pauses and moves exactly one frame at the project's frame rate; [direction] is +1 or -1. */
    fun stepFrame(direction: Int) {
        val document = session?.document?.value ?: return
        val fps = document.canvas.frameRate
        _previewPlayer.value?.pause()
        val frame = TimeFormat.frameIndex(document.editorState.playheadUs, fps) + direction.sign
        seekTo(TimeFormat.frameStartUs(frame, fps))
    }

    /** Goes to a typed time ([TimeFormat.parse]); false, and nothing moves, when it is not a time. */
    fun goTo(text: String): Boolean {
        val document = session?.document?.value ?: return false
        val target = TimeFormat.parse(text, document.canvas.frameRate) ?: return false
        seekTo(target)
        return true
    }

    /** Selects a clip, or clears the selection with null. The playhead stays where it is. */
    fun selectClip(clipId: String?) {
        val session = session ?: return
        if (clipId != null && session.document.value.timeline.clips.none { it.id == clipId }) return
        session.updateEditorState { it.copy(selectedClipId = clipId) }
    }

    /**
     * Opens a panel for the selected clip ([EditorTool.RATIO]: for the project; in a photo project:
     * for the photo); null closes it.
     */
    fun openTool(tool: EditorTool?) {
        val document = session?.document?.value ?: return
        val forProject = document.type == ProjectType.PHOTO || tool == EditorTool.RATIO
        val clipId = if (forProject) null else document.editorState.selectedClipId
        // Filters shows its looks on the clip's frame at the playhead as the panel opens.
        val frameUs = document.timeline.clips.firstOrNull { it.id == clipId }
            ?.takeIf { tool == EditorTool.FILTERS }
            ?.let { stillFrameTimeUs(it, document.editorState.playheadUs) } ?: 0L
        val opened = tool?.let { OpenPanel(it, clipId = clipId, frameUs = frameUs) }
        if (opened != null && !opened.isValidIn(document, offlineIds(document, readable.value))) return
        panel = opened
        shelf.show(filtersTargetOf(document, opened))
        // Crop is edited on a still frame that covers the preview, so playback stops.
        if (opened?.tool == EditorTool.CROP) _previewPlayer.value?.pause()
        _uiState.update { it.copy(tool = opened?.tool) }
    }

    /** Cuts the selected clip, or else the clip under the playhead, at the playhead; the right part is selected. */
    fun split() {
        val document = session?.document?.value ?: return
        val clipId = splitTarget(document, offlineIds(document, readable.value)) ?: return
        val newId = ids.newId()
        applyEdit { current ->
            current.splitClip(clipId, current.editorState.playheadUs, newId, clock.nowMillis()).selecting(newId)
        }
    }

    fun trim(clipId: String, edge: TrimEdge, deltaUs: Long) {
        if (isOffline(clipId)) return
        applyEdit { it.trimClip(clipId, edge, deltaUs, clock.nowMillis()) }
    }

    /** Puts a copy right after the clip and selects it. */
    fun duplicate(clipId: String) {
        if (isOffline(clipId)) return
        val newId = ids.newId()
        applyEdit { it.duplicateClip(clipId, newId, clock.nowMillis()).selecting(newId) }
    }

    fun move(clipId: String, toIndex: Int) {
        applyEdit { it.moveClip(clipId, toIndex, clock.nowMillis()) }
    }

    fun setSpeed(clipId: String, speed: Float) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipSpeed(clipId, speed, clock.nowMillis()) }
    }

    fun setVolume(clipId: String, volume: Float) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipVolume(clipId, volume, clock.nowMillis()) }
    }

    fun setTransform(clipId: String, transform: ClipTransform) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipTransform(clipId, transform, clock.nowMillis()) }
    }

    /** A video or photo clip's colour, as one undo step; the preview is rebuilt with it. */
    fun setClipGrade(clipId: String, grade: ColorGrade) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipGrade(clipId, grade, clock.nowMillis()) }
    }

    /** How long a photo clip is shown; other clips are left alone. */
    fun setPhotoDuration(clipId: String, durationUs: Long) {
        if (isOffline(clipId)) return
        applyEdit { document ->
            val clip = document.timeline.clips.firstOrNull { it.id == clipId }
            if (clip == null || document.asset(clip.assetId)?.kind != MediaKind.IMAGE) {
                document
            } else {
                document.trimClip(clipId, TrimEdge.END, durationUs - clip.durationUs, clock.nowMillis())
            }
        }
    }

    fun setAspect(ratio: AspectRatio) {
        applyEdit { it.setCanvasAspect(ratio, clock.nowMillis()) }
    }

    fun removeClip(clipId: String) {
        if (applyEdit { it.removeClip(clipId, clock.nowMillis()) }) _effects.trySend(EditorEffect.ClipRemoved(clipId))
    }

    /** Turns, flips or crops a photo project's photo. */
    fun setPhotoTransform(transform: ClipTransform) {
        applyEdit { it.setPhotoTransform(transform, clock.nowMillis()) }
    }

    /** A photo project's colour. */
    fun setPhotoGrade(grade: ColorGrade) {
        applyEdit { it.setPhotoGrade(grade, clock.nowMillis()) }
    }

    /** Moves, sizes, turns or fades an image layer. */
    fun updateLayer(layer: ImageLayer) {
        applyEdit { it.updateImageLayer(layer, clock.nowMillis()) }
    }

    /** Puts a layer at [toIndex], 0 being the bottom. */
    fun moveLayer(layerId: String, toIndex: Int) {
        applyEdit { it.moveImageLayer(layerId, toIndex, clock.nowMillis()) }
    }

    fun removeLayer(layerId: String) {
        if (applyEdit { it.removeImageLayer(layerId, clock.nowMillis()) } && selectedLayer.value == layerId) selectedLayer.value = null
    }

    /** Puts a frame around a layer on the canvas, or none with null. Not an edit. */
    fun selectLayer(layerId: String?) {
        val layers = session?.document?.value?.photo?.layers ?: return
        selectedLayer.value = layerId?.takeIf { id -> layers.any { it.id == id } }
    }

    fun undo() = step { current -> history.undo(current) }

    fun redo() = step { current -> history.redo(current) }

    /** Keeps the timeline zoom with the project; not an edit. */
    fun setTimelineZoom(dpPerSecond: Float) {
        if (!dpPerSecond.isFinite() || dpPerSecond <= 0f) return
        session?.updateEditorState { it.copy(timelineDpPerSecond = dpPerSecond) }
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
                history.clear()
                seen = session.document.value
                _uiState.update { it.copy(canUndo = false, canRedo = false) }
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
        // Layers just added come back picked, ready to be moved: the top new one, the last added.
        val before = layersBeforeAdding ?: return
        layersBeforeAdding = null
        val added = session?.document?.value?.photo?.layers?.lastOrNull { it.id !in before } ?: return
        selectedLayer.value = added.id
    }

    /** The gallery is opening for layers: the ones it adds will be those not here now. */
    fun onAddLayers() {
        layersBeforeAdding = session?.document?.value?.photo?.layers?.mapTo(HashSet()) { it.id }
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

    /** The workspace left the screen: pause and save now; a photo whose edits changed gets a new cover. */
    fun onStop() {
        stopped = true
        val session = session ?: return
        _previewPlayer.value?.pause()
        keepPlayhead(session)
        viewModelScope.launch { session.flush() }
        renderCover(session.document.value)
    }

    /** Leaves the project: everything is saved and the editor is no longer recorded as open. */
    fun close() {
        if (closed) return
        closed = true
        val session = session
        if (session != null) keepPlayhead(session)
        _previewPlayer.value?.release()
        _previewPlayer.value = null
        _photoPreview.value?.release()
        _photoPreview.value = null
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
        val type = opened.document.value.type
        val player = if (type == ProjectType.VIDEO) playerFactory.create() else null
        _previewPlayer.value = player
        if (type == ProjectType.PHOTO) {
            _photoPreview.value = photoPreviews.create()
            coverSpec = PhotoSpec.of(opened.document.value)
        }
        _uiState.update { it.copy(recovered = opened.recovered != null) }
        reportImportSkipped()
        applyStartTool()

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
            combine(opened.document, readable, selectedLayer, ::Triple).collect { (document, readable, layer) ->
                publish(document, readable, layer)
            }
        }
        if (player != null) {
            viewModelScope.launch { player.state.collect { onPreviewState(opened, it) } }
            viewModelScope.launch {
                combine(opened.document, readable, ::playable)
                    .filterNotNull()
                    .distinctUntilChanged()
                    // A newer project state replaces a composition still being built.
                    .collectLatest { load(player, opened, it.offline) }
            }
        }
    }

    private fun reportImportSkipped() {
        if (route.importSkipped <= 0 || savedState.get<Boolean>(KEY_SKIPPED_REPORTED) == true) return
        savedState[KEY_SKIPPED_REPORTED] = true
        _effects.trySend(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(route.importSkipped)))
    }

    /**
     * Opened by a Home quick tool: the first clip is selected, so its trim handles show, and Speed
     * opens its panel. Once only, like the import message, so a recreated editor keeps what the
     * person did since.
     */
    private fun applyStartTool() {
        val tool = route.startTool ?: return
        if (savedState.get<Boolean>(KEY_START_TOOL_APPLIED) == true) return
        savedState[KEY_START_TOOL_APPLIED] = true
        val first = session?.document?.value?.timeline?.clips?.firstOrNull() ?: return
        selectClip(first.id)
        if (tool == EditorStartTool.SPEED) openTool(EditorTool.SPEED)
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

    private fun publish(document: ProjectDocument, readable: Map<String, Boolean>, layerId: String?) {
        noticeOutsideEdit()
        val offline = offlineIds(document, readable)
        // A layer taken away (by undo, say) takes its frame with it.
        val selected = layerId?.takeIf { id -> document.photo.layers.any { it.id == id } }
        if (selected != layerId) selectedLayer.value = selected
        val openPanel = panel?.takeIf { it.isValidIn(document, offline) }
        panel = openPanel
        shelf.show(filtersTargetOf(document, openPanel))
        val clips = document.timeline.mainTrack?.clips.orEmpty().mapNotNull { clip ->
            val asset = document.asset(clip.assetId) ?: return@mapNotNull null
            ClipUi(clip = clip, asset = asset, offline = asset.id in offline)
        }
        val photo = if (document.type == ProjectType.PHOTO) {
            document.basePhoto?.let { it.toPhotoUi(offline = it.id in offline) }
        } else {
            null
        }
        val photoEditor = if (document.type == ProjectType.PHOTO) photoEditorOf(document, offline, selected) else null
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
                photoEditor = photoEditor,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                canSplit = splitTarget(document, offline) != null,
                tool = openPanel?.tool,
                playheadUs = document.editorState.playheadUs,
                durationUs = document.durationUs,
                timelineDpPerSecond = document.editorState.timelineDpPerSecond,
            )
        }
    }

    /** Copies the `.cube` file at [uri] into the looks library and puts it on what Filters is open for, at 100%. */
    fun importLut(uri: String, displayName: String?) {
        // A name that is known must say it is a look; some providers name nothing, and then the file itself decides.
        if (displayName != null && !displayName.endsWith(CUBE_SUFFIX, ignoreCase = true)) {
            _effects.trySend(EditorEffect.ShowMessage(EditorMessage.NotALut))
            return
        }
        viewModelScope.launch {
            // The copy finishes even if the editor closes meanwhile.
            val result = appScope.async { looks.importLut(uri, displayName ?: DEFAULT_LUT_NAME) }.await()
            val message = when (result) {
                is LutImport.Imported -> return@launch editFiltersGrade { it.copy(filter = FilterChoice.lut(result.lut.id, 1f)) }
                is LutImport.Refused -> EditorMessage.LutRefused(result.reason)
                LutImport.Full -> EditorMessage.LutsFull
                LutImport.Unreadable -> EditorMessage.LutUnreadable
            }
            _effects.trySend(EditorEffect.ShowMessage(message))
        }
    }

    /** Keeps the whole colour of what Filters is open for as a preset named [name]. */
    fun savePreset(name: String) {
        val grade = filtersGrade() ?: return
        appScope.launch {
            if (looks.savePreset(name, grade) == null) _effects.trySend(EditorEffect.ShowMessage(EditorMessage.PresetsFull))
        }
    }

    fun renameLut(id: String, name: String) {
        appScope.launch { looks.renameLut(id, name) }
    }

    /** Projects that use the look render without it from now on, and their Filters panel says so. */
    fun deleteLut(id: String) {
        appScope.launch { looks.deleteLut(id) }
    }

    fun renamePreset(id: String, name: String) {
        appScope.launch { looks.renamePreset(id, name) }
    }

    fun deletePreset(id: String) {
        appScope.launch { looks.deletePreset(id) }
    }

    /** The grade the open Filters panel changes: the photo's, or its clip's; null when Filters is not open. */
    private fun filtersGrade(): ColorGrade? {
        val document = session?.document?.value ?: return null
        val open = panel?.takeIf { it.tool == EditorTool.FILTERS && it.isValidIn(document, offlineIds(document, readable.value)) }
            ?: return null
        if (document.type == ProjectType.PHOTO) return document.photo.grade
        return document.timeline.clips.firstOrNull { it.id == open.clipId }?.grade
    }

    /** Changes [filtersGrade] as one undo step. */
    private fun editFiltersGrade(edit: (ColorGrade) -> ColorGrade) {
        val document = session?.document?.value ?: return
        val grade = filtersGrade() ?: return
        if (document.type == ProjectType.PHOTO) setPhotoGrade(edit(grade)) else panel?.clipId?.let { setClipGrade(it, edit(grade)) }
    }

    /** What the open Filters panel shows its looks on; null when Filters is not open. */
    private fun filtersTargetOf(document: ProjectDocument, open: OpenPanel?): LookShelf.Target? {
        if (open?.tool != EditorTool.FILTERS) return null
        if (document.type == ProjectType.PHOTO) {
            val spec = PhotoSpec.of(document) ?: return null
            return LookShelf.Target(LookPicture.Photo(spec.base, spec.transform), spec.grade)
        }
        val clip = document.timeline.clips.firstOrNull { it.id == open.clipId } ?: return null
        val asset = document.asset(clip.assetId) ?: return null
        val picture = when (asset.kind) {
            MediaKind.IMAGE -> LookPicture.Photo(PhotoImage(asset.uri, asset.rotationDegrees, PixelSize(asset.width, asset.height)), clip.transform)
            MediaKind.VIDEO -> LookPicture.Frame(asset.uri, open.frameUs, clip.transform)
            else -> return null
        }
        return LookShelf.Target(picture, clip.grade)
    }

    /** Renders a photo project's cover once its photo looks different from the cover it has. */
    private fun renderCover(document: ProjectDocument) {
        if (document.type != ProjectType.PHOTO) return
        val base = document.basePhoto ?: return
        if (base.id in offlineIds(document, readable.value)) return
        val spec = PhotoSpec.of(document) ?: return
        if (spec == coverSpec) return
        coverSpec = spec
        appScope.launch {
            val jpeg = covers.jpeg(spec) ?: return@launch
            try {
                repository.setThumbnail(route.projectId, jpeg)
            } catch (_: IOException) {
                // The cover stays as it was; the next stop after an edit tries again.
            } catch (_: ProjectUnavailableException) {
            }
        }
    }

    /**
     * Applies a content edit as one undo step. False when it changed nothing: an unknown clip, an
     * edit that does not apply, or a value already set.
     */
    private fun applyEdit(edit: (ProjectDocument) -> ProjectDocument): Boolean {
        val session = session ?: return false
        noticeOutsideEdit()
        val before = session.document.value
        val after = edit(before)
        if (after.content == before.content) return false
        history.record(before)
        seen = after
        session.edit { after }
        return true
    }

    /** Undo or redo: [take] gives the document to go to, whose content replaces the current one. */
    private fun step(take: (ProjectDocument) -> ProjectDocument?) {
        val session = session ?: return
        noticeOutsideEdit()
        val current = session.document.value
        val target = take(current) ?: return
        val restored = current.withContentOf(target)
        seen = restored
        session.edit { restored }
    }

    /**
     * Keeps a change made elsewhere as an undo step, so undo goes back past it rather than losing
     * it. Reads the session's document as it is now: an emission the collector gets late is not a change.
     */
    private fun noticeOutsideEdit() {
        val current = session?.document?.value ?: return
        val previous = seen
        if (previous != null && previous.content != current.content) history.record(previous)
        seen = current
    }

    private fun isOffline(clipId: String): Boolean {
        val document = session?.document?.value ?: return true
        val clip = document.timeline.clips.firstOrNull { it.id == clipId } ?: return false
        return clip.assetId in offlineIds(document, readable.value)
    }

    private fun onPreviewState(session: ProjectSession, preview: PreviewState) {
        _uiState.update { it.copy(preview = preview) }
        if (!scrubbing) followPlayer(session, preview)
    }

    /** Moves the playhead to where the player is, unless the player is where the playhead put it. */
    private fun followPlayer(session: ProjectSession, preview: PreviewState) {
        // Only a ready player knows where it is; before that it reports zero.
        if (!preview.ready) return
        val document = session.document.value
        val offline = offlineIds(document, readable.value)
        val playheadUs = document.editorState.playheadUs
        // The player counts whole milliseconds, so a playhead on an exact frame is left alone.
        if (abs(preview.positionUs - previewTimeOf(playheadUs, document, offline)) < PLAYER_STEP_US) return
        val timelineUs = timelineTimeOf(preview.positionUs, document, offline)
        session.updateEditorState { it.copy(playheadUs = timelineUs) }
    }

    private fun keepPlayhead(session: ProjectSession) {
        val preview = _previewPlayer.value?.state?.value ?: return
        followPlayer(session, preview)
    }

    /**
     * Hands the player the project as it is now, starting from the playhead. The composition is
     * built off the main thread (its looks may be read from files) and handed over on it.
     */
    @OptIn(UnstableApi::class)
    private suspend fun load(player: PreviewPlayer, session: ProjectSession, offline: Set<String>) {
        val document = session.document.value
        val composition = withContext(compute) { compositions.build(document, offline) }
        // The playhead may have moved while it was built; the clips have not, or this load would be cancelled.
        val startUs = previewTimeOf(session.document.value.editorState.playheadUs, document, offline)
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

    /** A panel open for [clipId] (null: for the project). */
    private data class OpenPanel(val tool: EditorTool, val clipId: String?, val frameUs: Long = 0) {
        /**
         * Still usable: in a photo project, a photo tool on a photo that can be opened (Info on any);
         * otherwise its clip is the selected one, online, and of a kind the tool applies to.
         */
        fun isValidIn(document: ProjectDocument, offline: Set<String>): Boolean {
            if (document.type == ProjectType.PHOTO) {
                val photo = document.basePhoto ?: return false
                return when (tool) {
                    EditorTool.INFO -> true
                    EditorTool.CROP, EditorTool.ADJUST, EditorTool.FILTERS, EditorTool.LAYERS -> photo.id !in offline
                    else -> false
                }
            }
            if (tool == EditorTool.RATIO) return true
            if (clipId == null || document.editorState.selectedClipId != clipId) return false
            val clip = document.timeline.clips.firstOrNull { it.id == clipId } ?: return false
            val asset = document.asset(clip.assetId) ?: return false
            if (asset.id in offline) return false
            return when (tool) {
                EditorTool.SPEED -> asset.kind == MediaKind.VIDEO
                EditorTool.VOLUME -> asset.kind == MediaKind.VIDEO && asset.hasAudio
                EditorTool.CROP, EditorTool.ADJUST, EditorTool.FILTERS -> asset.isVisual
                EditorTool.DURATION -> asset.kind == MediaKind.IMAGE
                EditorTool.RATIO -> true
                EditorTool.LAYERS, EditorTool.INFO -> false
            }
        }
    }

    private companion object {
        const val KEY_SKIPPED_REPORTED = "import_skipped_reported"
        const val KEY_START_TOOL_APPLIED = "start_tool_applied"

        /** The player reports its position in whole milliseconds. */
        const val PLAYER_STEP_US = 1_000L

        const val CUBE_SUFFIX = ".cube"

        /** The name of an imported look whose file names neither itself nor its title. */
        const val DEFAULT_LUT_NAME = "LUT"
    }
}

/** What undo and redo restore, and what counts as an edit: not the name, playhead or selection. */
private data class Content(val timeline: Timeline, val assets: List<MediaAsset>, val canvas: Canvas, val photo: PhotoEdit)

private val ProjectDocument.content: Content get() = Content(timeline, assets, canvas, photo)

/**
 * [target]'s timeline, media, canvas and photo edits with this document's name, playhead and
 * zoom. The selection is [target]'s, when its clip exists there.
 */
private fun ProjectDocument.withContentOf(target: ProjectDocument): ProjectDocument {
    val restored = copy(timeline = target.timeline, assets = target.assets, canvas = target.canvas, photo = target.photo)
    val selection = target.editorState.selectedClipId?.takeIf { id -> target.timeline.clips.any { it.id == id } }
    return restored.withEditorState(
        editorState.copy(selectedClipId = selection, playheadUs = editorState.playheadUs.coerceIn(0, restored.durationUs)),
    )
}

/** This document with [clipId] selected, or this same document when nothing was edited. */
private fun ProjectDocument.selecting(clipId: String): ProjectDocument =
    if (timeline.clips.none { it.id == clipId }) this else withEditorState(editorState.copy(selectedClipId = clipId))

private fun offlineIds(document: ProjectDocument, readable: Map<String, Boolean>): Set<String> =
    document.assets.filter { readable[it.uri] == false }.mapTo(mutableSetOf()) { it.id }

/** The clip Split cuts: the selected one, else the one under the playhead, if it is online and can be cut there. */
private fun splitTarget(document: ProjectDocument, offline: Set<String>): String? {
    val playheadUs = document.editorState.playheadUs
    val clip = document.editorState.selectedClipId?.let { id -> document.timeline.clips.firstOrNull { it.id == id } }
        ?: document.timeline.mainTrack?.clips?.firstOrNull { playheadUs >= it.startUs && playheadUs < it.endUs }
        ?: return null
    return clip.id.takeIf { clip.assetId !in offline && document.canSplit(clip.id, playheadUs) }
}

/** Main-track clips in timeline order, with whether the preview plays them (offline media and missing assets are left out). */
private fun timelineClips(document: ProjectDocument, offline: Set<String>): List<Pair<Clip, Boolean>> =
    document.timeline.mainTrack?.clips.orEmpty()
        .sortedBy { it.startUs }
        .map { clip ->
            val asset = document.asset(clip.assetId)
            clip to (asset != null && asset.isVisual && asset.id !in offline)
        }

/** Where timeline time [timelineUs] is in the preview; inside a clip the preview leaves out, where the next played clip starts. */
internal fun previewTimeOf(timelineUs: Long, document: ProjectDocument, offline: Set<String>): Long {
    var playedUs = 0L
    for ((clip, plays) in timelineClips(document, offline)) {
        if (timelineUs < clip.endUs) return if (plays) playedUs + (timelineUs - clip.startUs).coerceAtLeast(0) else playedUs
        if (plays) playedUs += clip.durationUs
    }
    return playedUs
}

/** Where preview time [previewUs] is on the timeline. */
internal fun timelineTimeOf(previewUs: Long, document: ProjectDocument, offline: Set<String>): Long {
    var playedUs = 0L
    var endUs = 0L
    for ((clip, plays) in timelineClips(document, offline)) {
        if (!plays) continue
        if (previewUs < playedUs + clip.durationUs) return clip.startUs + (previewUs - playedUs).coerceAtLeast(0)
        playedUs += clip.durationUs
        endUs = clip.endUs
    }
    return endUs
}

/** The photo editor for [document], a photo project; the photo is drawn only while it can be opened. */
private fun photoEditorOf(document: ProjectDocument, offline: Set<String>, selectedLayerId: String?): PhotoEditorUi {
    val base = document.basePhoto
    return PhotoEditorUi(
        spec = if (base == null || base.id in offline) null else PhotoSpec.of(document),
        edit = document.photo,
        selectedLayerId = selectedLayerId,
        layers = document.photo.layers.mapNotNull { layer ->
            document.asset(layer.assetId)?.let { LayerUi(layer, it, offline = it.id in offline) }
        },
    )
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
