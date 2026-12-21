package com.frameflow.studio.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.importing.ImportItem
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.session.SessionTracker
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Home lists at most this many recent projects; the rest are one tap away in Projects. */
const val RECENT_PROJECT_COUNT = 5

/** Files read so far out of those picked, while an import runs. */
data class ImportProgress(val done: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

data class HomeUiState(
    /** False until the project list has been read once, so nothing flashes "empty" at launch. */
    val loaded: Boolean = false,
    /** Most recently edited first. */
    val recent: List<ProjectSummary> = emptyList(),
    val draftCount: Int = 0,
    /** The project the previous run left open in the editor, while it still exists. */
    val resume: ProjectSummary? = null,
    val importing: ImportProgress? = null,
)

sealed interface HomeEffect {
    data class OpenEditor(val projectId: String, val skipped: Int) : HomeEffect

    data class ShowMessage(val message: HomeMessage) : HomeEffect
}

enum class HomeMessage { NothingImported, ImportFailed }

@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: ProjectRepository,
    private val tracker: SessionTracker,
    private val importer: ImportMediaUseCase,
) : ViewModel() {

    private val importing = MutableStateFlow<ImportProgress?>(null)
    private var importJob: Job? = null

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeProjects(),
        tracker.pendingResume,
        importing,
    ) { projects, pendingId, progress ->
        HomeUiState(
            loaded = true,
            recent = projects.take(RECENT_PROJECT_COUNT),
            draftCount = projects.count { it.isDraft },
            resume = pendingId?.let { id -> projects.firstOrNull { it.id == id } },
            importing = progress,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HomeUiState())

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects: Flow<HomeEffect> = _effects.receiveAsFlow()

    /** Stops offering the project the previous run left open; it stays in the project list. */
    fun dismissResume() {
        viewModelScope.launch { tracker.dismissResume() }
    }

    /** Makes a new video project from files picked in the system file picker, in their order. */
    fun importFiles(uris: List<String>) {
        if (uris.isEmpty() || importJob?.isActive == true) return
        importJob = viewModelScope.launch {
            importing.value = ImportProgress(0, uris.size)
            try {
                val result = importer.createProject(ProjectType.VIDEO, uris.map { ImportItem(it) }) { done, total ->
                    importing.value = ImportProgress(done, total)
                }
                val projectId = result.projectId
                _effects.send(
                    if (projectId == null) {
                        HomeEffect.ShowMessage(HomeMessage.NothingImported)
                    } else {
                        HomeEffect.OpenEditor(projectId, result.skipped)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                _effects.send(HomeEffect.ShowMessage(HomeMessage.ImportFailed))
            } finally {
                importing.value = null
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
