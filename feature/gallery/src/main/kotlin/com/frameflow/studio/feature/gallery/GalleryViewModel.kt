package com.frameflow.studio.feature.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.importing.ImportItem
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.importing.OverlayAdd
import com.frameflow.studio.core.data.importing.ReplaceResult
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.store.AlbumGrouping
import com.frameflow.studio.core.media.store.DeviceAlbum
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.media.store.MediaStoreSource
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportProgress(val done: Int, val total: Int) {
    val fraction: Float
        get() = if (total == 0) 0f else done.toFloat() / total
}

data class GalleryUiState(
    val mode: GalleryMode,
    /** How many may be picked: the mode's limit, or the route's when it asks for fewer. */
    val maxSelection: Int = mode.maxSelection,
    val tab: GalleryTab = mode.tabs.first(),
    /** Null until the screen has checked the permission. */
    val access: MediaAccessLevel? = null,
    val loading: Boolean = false,
    val videos: List<DeviceMedia> = emptyList(),
    val photos: List<DeviceMedia> = emptyList(),
    val albums: List<DeviceAlbum> = emptyList(),
    val openAlbum: DeviceAlbum? = null,
    val albumItems: List<DeviceMedia> = emptyList(),
    val selection: SelectionState = SelectionState(),
    /** The picked items in pick order, for the tray. */
    val selectedItems: List<DeviceMedia> = emptyList(),
    /** How long the picked items play for: videos at their length, photos at the photo duration. */
    val totalDurationUs: Long = 0,
    val importProgress: ImportProgress? = null,
    val previewItem: DeviceMedia? = null,
) {
    val tabs: List<GalleryTab>
        get() = mode.tabs

    val isImporting: Boolean
        get() = importProgress != null
}

sealed interface GalleryEffect {
    data class OpenEditor(val projectId: String, val skipped: Int) : GalleryEffect

    /** Added or relinked; [skipped] items could not be read. */
    data class Finished(val skipped: Int) : GalleryEffect

    /**
     * The picks of a mode that hands them over unread, Compress's one video or Auto Edit's media:
     * their [uris] in the order picked, and when each was taken ([dates], 0 when unknown).
     */
    data class Picked(val uris: List<String>, val dates: List<Long>) : GalleryEffect

    data class ShowMessage(val message: GalleryMessage) : GalleryEffect
}

sealed interface GalleryMessage {
    data class LimitReached(val max: Int) : GalleryMessage

    /** None of the chosen items could be read. */
    data object NothingImported : GalleryMessage

    /** The chosen file cannot stand in for the missing one. */
    data object CannotUse : GalleryMessage

    /** The project to add to cannot be opened. */
    data object ProjectUnavailable : GalleryMessage

    /** Saving the project failed, e.g. the device is out of space. */
    data object ImportFailed : GalleryMessage

    /** Every overlay lane is taken at the time the overlay was to go. */
    data object NoRoomForOverlay : GalleryMessage

    /** The chosen video is too short for the clip it was to replace, even slowed down. */
    data object TooShortToReplace : GalleryMessage
}

@HiltViewModel(assistedFactory = GalleryViewModel.Factory::class)
class GalleryViewModel @AssistedInject constructor(
    @Assisted private val route: GalleryRoute,
    private val source: MediaStoreSource,
    private val importer: ImportMediaUseCase,
    private val repository: ProjectRepository,
    settings: SettingsRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: GalleryRoute): GalleryViewModel
    }

    private val mode = route.mode
    private val maxSelection = route.maxSelection
    private val _uiState = MutableStateFlow(GalleryUiState(mode, maxSelection))
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val _effects = Channel<GalleryEffect>(Channel.BUFFERED)
    val effects: Flow<GalleryEffect> = _effects.receiveAsFlow()

    private val access = MutableStateFlow<MediaAccessLevel?>(null)
    private val reloads = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val photoDurationUs = settings.settings.map { it.photoDurationUs }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_PHOTO_DURATION_US)
    private var library: List<DeviceMedia> = emptyList()
    private var importJob: Job? = null

    init {
        viewModelScope.launch {
            access.filterNotNull().collectLatest { level ->
                if (level.canRead) {
                    merge(flowOf(Unit), reloads, source.changes()).collectLatest { load() }
                } else {
                    showLibrary(emptyList())
                }
            }
        }
    }

    /** The screen reports what it may read, on start and whenever it comes back to the front. */
    fun onAccessChanged(level: MediaAccessLevel) {
        _uiState.update { it.copy(access = level) }
        // With partial access the user may have shared other items since the last look.
        if (level == MediaAccessLevel.PARTIAL && access.value == level) reloads.tryEmit(Unit)
        access.value = level
    }

    fun selectTab(tab: GalleryTab) {
        if (tab in mode.tabs) _uiState.update { it.copy(tab = tab) }
    }

    fun openAlbum(album: DeviceAlbum) {
        _uiState.update { it.copy(openAlbum = album, albumItems = itemsIn(album)) }
    }

    fun closeAlbum() {
        _uiState.update { it.copy(openAlbum = null, albumItems = emptyList()) }
    }

    /** Picks or unpicks [item]. */
    fun toggle(item: DeviceMedia) {
        val state = _uiState.value
        if (state.isImporting) return
        when (val result = state.selection.toggle(item.id, maxSelection)) {
            is SelectionResult.Changed -> {
                val known = (state.selectedItems + item).associateBy { it.id }
                updateSelection(result.state) { known[it] }
            }
            SelectionResult.LimitReached ->
                _effects.trySend(GalleryEffect.ShowMessage(GalleryMessage.LimitReached(maxSelection)))
        }
    }

    /** Takes [id] out of the selection; the ones after it move up a number. */
    fun remove(id: Long) {
        val state = _uiState.value
        if (state.isImporting) return
        val known = state.selectedItems.associateBy { it.id }
        updateSelection(state.selection.remove(id)) { known[it] }
    }

    fun showPreview(item: DeviceMedia) = _uiState.update { it.copy(previewItem = item) }

    fun closePreview() = _uiState.update { it.copy(previewItem = null) }

    /** Imports the picked items: makes the project, adds to it, or relinks. */
    fun confirm() {
        val items = _uiState.value.selectedItems
        if (items.isNotEmpty()) startImport(items.map { ImportItem(it.uri, it) })
    }

    /**
     * Imports what the system photo picker returned; the gallery knows nothing more about these.
     * Not every picker keeps to the limit it is given, so what is past it is left out.
     */
    fun onPickedWithSystemPicker(uris: List<String>) {
        if (uris.isNotEmpty()) startImport(uris.take(maxSelection).map { ImportItem(it) })
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    private suspend fun load() {
        if (library.isEmpty()) _uiState.update { it.copy(loading = true) }
        val media = try {
            source.query(mode.kinds)
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            // A broken MediaStore row or provider: show what we have rather than crash the screen.
            library
        }
        showLibrary(media)
    }

    private fun showLibrary(media: List<DeviceMedia>) {
        library = media
        val byId = media.associateBy { it.id }
        val albums = AlbumGrouping.group(media)
        _uiState.update { state ->
            val openAlbum = state.openAlbum?.let { open -> albums.firstOrNull { it.id == open.id } }
            val selection = state.selection.retainAll(byId.keys)
            state.copy(
                loading = false,
                videos = media.filter { it.kind == MediaKind.VIDEO },
                photos = media.filter { it.kind == MediaKind.IMAGE },
                albums = albums,
                openAlbum = openAlbum,
                albumItems = openAlbum?.let(::itemsIn).orEmpty(),
                previewItem = state.previewItem?.let { byId[it.id] },
            ).withSelection(selection) { byId[it] }
        }
    }

    private fun itemsIn(album: DeviceAlbum): List<DeviceMedia> =
        if (album.id == null) library else library.filter { it.bucketId == album.id }

    private fun updateSelection(selection: SelectionState, lookup: (Long) -> DeviceMedia?) {
        _uiState.update { it.withSelection(selection, lookup) }
    }

    private fun GalleryUiState.withSelection(selection: SelectionState, lookup: (Long) -> DeviceMedia?): GalleryUiState {
        val items = selection.ids.mapNotNull(lookup)
        val photoUs = photoDurationUs.value
        return copy(
            selection = selection,
            selectedItems = items,
            totalDurationUs = items.sumOf { if (it.kind == MediaKind.IMAGE) photoUs else it.durationMs * 1_000 },
        )
    }

    private fun startImport(items: List<ImportItem>) {
        if (importJob?.isActive == true) return
        importJob = viewModelScope.launch {
            _uiState.update { it.copy(importProgress = ImportProgress(0, items.size)) }
            try {
                _effects.send(runImport(items))
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                _effects.send(GalleryEffect.ShowMessage(GalleryMessage.ImportFailed))
            } finally {
                _uiState.update { it.copy(importProgress = null) }
            }
        }
    }

    private suspend fun runImport(items: List<ImportItem>): GalleryEffect {
        val onProgress = { done: Int, total: Int ->
            _uiState.update { it.copy(importProgress = ImportProgress(done, total)) }
        }
        return when (mode) {
            GalleryMode.NEW_VIDEO_PROJECT, GalleryMode.NEW_PHOTO_PROJECT, GalleryMode.QUICK_TRIM, GalleryMode.QUICK_SPEED,
            GalleryMode.QUICK_SCENES, GalleryMode.QUICK_CUTOUT, GalleryMode.QUICK_RETOUCH, GalleryMode.QUICK_ERASE, GalleryMode.QUICK_UPSCALE,
            GalleryMode.QUICK_ENHANCE, GalleryMode.QUICK_REFRAME, GalleryMode.QUICK_CAPTIONS,
            -> {
                val photo = mode == GalleryMode.NEW_PHOTO_PROJECT || mode == GalleryMode.QUICK_CUTOUT || mode == GalleryMode.QUICK_RETOUCH ||
                    mode == GalleryMode.QUICK_ERASE || mode == GalleryMode.QUICK_UPSCALE || mode == GalleryMode.QUICK_ENHANCE
                val type = if (photo) ProjectType.PHOTO else ProjectType.VIDEO
                val result = importer.createProject(type, items, onProgress)
                val projectId = result.projectId ?: return GalleryEffect.ShowMessage(GalleryMessage.NothingImported)
                GalleryEffect.OpenEditor(projectId, result.skipped)
            }
            GalleryMode.ADD_TO_PROJECT -> withProjectSession { session ->
                val result = importer.addToProject(session, items, onProgress)
                if (result.imported == 0) {
                    GalleryEffect.ShowMessage(GalleryMessage.NothingImported)
                } else {
                    GalleryEffect.Finished(result.skipped)
                }
            }
            GalleryMode.ADD_LAYERS -> withProjectSession { session ->
                val result = importer.addLayers(session, items, onProgress)
                if (result.imported == 0) {
                    GalleryEffect.ShowMessage(GalleryMessage.NothingImported)
                } else {
                    GalleryEffect.Finished(result.skipped)
                }
            }
            GalleryMode.COMPRESS, GalleryMode.AUTO_EDIT, GalleryMode.TEMPLATE, GalleryMode.TEMPLATE_SLOT ->
                GalleryEffect.Picked(items.map { it.uri }, items.map { it.hint?.dateTakenMillis ?: 0L })
            GalleryMode.REPLACE_CLIP -> withProjectSession { session ->
                val clipId = route.clipId ?: return@withProjectSession GalleryEffect.ShowMessage(GalleryMessage.ProjectUnavailable)
                when (importer.replaceClip(session, clipId, items.first())) {
                    ReplaceResult.REPLACED -> GalleryEffect.Finished(skipped = 0)
                    ReplaceResult.UNREADABLE -> GalleryEffect.ShowMessage(GalleryMessage.CannotUse)
                    ReplaceResult.TOO_SHORT -> GalleryEffect.ShowMessage(GalleryMessage.TooShortToReplace)
                }
            }
            GalleryMode.ADD_OVERLAY -> withProjectSession { session ->
                when (importer.addOverlay(session, items.first(), route.atUs ?: 0L)) {
                    OverlayAdd.ADDED -> GalleryEffect.Finished(skipped = 0)
                    OverlayAdd.UNREADABLE -> GalleryEffect.ShowMessage(GalleryMessage.NothingImported)
                    OverlayAdd.NO_ROOM -> GalleryEffect.ShowMessage(GalleryMessage.NoRoomForOverlay)
                }
            }
            GalleryMode.CUTOUT_BACKGROUND -> withProjectSession { session ->
                if (importer.setCutoutBackground(session, items.first())) {
                    GalleryEffect.Finished(skipped = 0)
                } else {
                    GalleryEffect.ShowMessage(GalleryMessage.CannotUse)
                }
            }
            GalleryMode.RELINK_VIDEO, GalleryMode.RELINK_IMAGE -> withProjectSession { session ->
                val assetId = route.assetId ?: return@withProjectSession GalleryEffect.ShowMessage(GalleryMessage.ProjectUnavailable)
                val result = importer.relink(session, assetId, items.first())
                if (result.imported == 0) GalleryEffect.ShowMessage(GalleryMessage.CannotUse) else GalleryEffect.Finished(0)
            }
        }
    }

    /** Runs [block] on the project's open session, or opens one just for it. */
    private suspend fun withProjectSession(block: suspend (ProjectSession) -> GalleryEffect): GalleryEffect {
        val projectId = route.projectId ?: return GalleryEffect.ShowMessage(GalleryMessage.ProjectUnavailable)
        repository.activeSession(projectId)?.let { return block(it) }
        val session = try {
            repository.openSession(projectId, viewModelScope)
        } catch (_: ProjectUnavailableException) {
            return GalleryEffect.ShowMessage(GalleryMessage.ProjectUnavailable)
        }
        return try {
            block(session)
        } finally {
            session.close()
        }
    }

    private companion object {
        const val DEFAULT_PHOTO_DURATION_US = 3_000_000L
    }
}
