package com.frameflow.studio.feature.projects

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.files.DocumentStreams
import com.frameflow.studio.core.data.project.InvalidProjectFileException
import com.frameflow.studio.core.data.project.ProjectFileCodec
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.model.ProjectFilter
import com.frameflow.studio.core.model.ProjectSort
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.feature.projects.navigation.ProjectsRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.text.Collator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The projects whose name contains [text] (ignoring case) and that pass [filter], in [sort]
 * order. Ties keep the most recently edited first.
 */
fun List<ProjectSummary>.query(text: String, filter: ProjectFilter, sort: ProjectSort): List<ProjectSummary> {
    val needle = text.trim()
    val matching = filter { project ->
        val kept = when (filter) {
            ProjectFilter.ALL -> true
            ProjectFilter.VIDEO -> project.type == ProjectType.VIDEO
            ProjectFilter.PHOTO -> project.type == ProjectType.PHOTO
            ProjectFilter.DRAFTS -> project.isDraft
        }
        kept && (needle.isEmpty() || project.name.contains(needle, ignoreCase = true))
    }
    val lastEditedFirst = compareByDescending<ProjectSummary> { it.updatedAtMillis }
    val order = when (sort) {
        ProjectSort.LAST_EDITED -> lastEditedFirst
        // Letters before accents and case, as people read names: "Émile" sits with the E's.
        ProjectSort.NAME -> {
            val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
            Comparator<ProjectSummary> { a, b -> collator.compare(a.name, b.name) }.then(lastEditedFirst)
        }
        ProjectSort.CREATED -> compareByDescending<ProjectSummary> { it.createdAtMillis }.then(lastEditedFirst)
        ProjectSort.DURATION -> compareByDescending<ProjectSummary> { it.durationUs }.then(lastEditedFirst)
    }
    return matching.sortedWith(order)
}

data class ProjectsUiState(
    /** False until the list has been read once, so nothing claims "no projects" at launch. */
    val loaded: Boolean = false,
    val query: String = "",
    val filter: ProjectFilter = ProjectFilter.ALL,
    val sort: ProjectSort = ProjectSort.LAST_EDITED,
    /** The projects to show: searched, filtered and sorted. */
    val projects: List<ProjectSummary> = emptyList(),
    /** Every project not in Recently deleted, before search and filter. */
    val totalCount: Int = 0,
    val trashCount: Int = 0,
    /** A copy, export or import is running. */
    val working: Boolean = false,
) {
    val hasNoProjects: Boolean get() = loaded && totalCount == 0
    val hasNoMatches: Boolean get() = loaded && totalCount > 0 && projects.isEmpty()

    /** Whether the line counting the projects shows: not while a search or filter matches nothing. */
    val showsCount: Boolean get() = !hasNoMatches
}

sealed interface ProjectsEffect {
    /** Ask where to save the project file; answer with [ProjectsViewModel.onExportTarget]. */
    data class RequestExport(val projectId: String, val suggestedName: String) : ProjectsEffect

    /** Ask which project file to import; answer with [ProjectsViewModel.onImportSource]. */
    data object RequestImport : ProjectsEffect

    data class OpenEditor(val projectId: String) : ProjectsEffect

    /** Offer Undo, which is [ProjectsViewModel.undoDelete]. */
    data class MovedToTrash(val projectId: String, val name: String) : ProjectsEffect

    data class ShowMessage(val message: ProjectsMessage) : ProjectsEffect
}

enum class ProjectsMessage {
    Duplicated,
    Exported,
    ExportFailed,

    /** The export failed and the half-written file could not be deleted from the folder. */
    ExportFailedPartial,
    NotAProjectFile,

    /** The file says it is a FRAMEFLOW project but is damaged. */
    DamagedProjectFile,
    ImportFailed,
    ProjectUnavailable,
    ActionFailed,
}

@HiltViewModel(assistedFactory = ProjectsViewModel.Factory::class)
class ProjectsViewModel @AssistedInject constructor(
    @Assisted route: ProjectsRoute,
    private val savedState: SavedStateHandle,
    private val repository: ProjectRepository,
    private val documents: DocumentStreams,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: ProjectsRoute): ProjectsViewModel
    }

    private val running = MutableStateFlow(0)

    private val choices = combine(
        savedState.getStateFlow(KEY_QUERY, ""),
        savedState.getStateFlow(KEY_FILTER, route.filter),
        savedState.getStateFlow(KEY_SORT, ProjectSort.LAST_EDITED),
    ) { query, filter, sort -> Triple(query, filter, sort) }

    val uiState: StateFlow<ProjectsUiState> = combine(
        repository.observeProjects(),
        repository.observeTrash(),
        choices,
        running,
    ) { projects, trash, (query, filter, sort), running ->
        ProjectsUiState(
            loaded = true,
            query = query,
            filter = filter,
            sort = sort,
            projects = projects.query(query, filter, sort),
            totalCount = projects.size,
            trashCount = trash.size,
            working = running > 0,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        ProjectsUiState(
            query = savedState[KEY_QUERY] ?: "",
            filter = savedState[KEY_FILTER] ?: route.filter,
            sort = savedState[KEY_SORT] ?: ProjectSort.LAST_EDITED,
        ),
    )

    private val _effects = Channel<ProjectsEffect>(Channel.BUFFERED)
    val effects: Flow<ProjectsEffect> = _effects.receiveAsFlow()

    fun setQuery(text: String) {
        savedState[KEY_QUERY] = text
    }

    fun setFilter(filter: ProjectFilter) {
        savedState[KEY_FILTER] = filter
    }

    fun setSort(sort: ProjectSort) {
        savedState[KEY_SORT] = sort
    }

    fun clearSearchAndFilter() {
        savedState[KEY_QUERY] = ""
        savedState[KEY_FILTER] = ProjectFilter.ALL
    }

    fun rename(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        act { repository.rename(id, trimmed) }
    }

    fun duplicate(id: String) = act(showWorking = true) {
        repository.duplicate(id)
        _effects.send(ProjectsEffect.ShowMessage(ProjectsMessage.Duplicated))
    }

    fun delete(id: String) = act {
        val name = repository.observeSummary(id).first()?.name ?: throw unavailable(id)
        repository.moveToTrash(id)
        _effects.send(ProjectsEffect.MovedToTrash(id, name))
    }

    fun undoDelete(id: String) = act { repository.restoreFromTrash(id) }

    fun requestExport(id: String) = act {
        val name = repository.observeSummary(id).first()?.name ?: throw unavailable(id)
        // Kept across process death: the picker can outlive the app.
        savedState[KEY_PENDING_EXPORT] = id
        _effects.send(ProjectsEffect.RequestExport(id, ProjectFileCodec.fileNameFor(name)))
    }

    /** Where the user chose to save the requested project file; null if they backed out. */
    fun onExportTarget(uri: String?) {
        val id = savedState.get<String>(KEY_PENDING_EXPORT) ?: return
        savedState.remove<String>(KEY_PENDING_EXPORT)
        if (uri == null) return
        act(showWorking = true, failure = ProjectsMessage.ExportFailed) {
            try {
                documents.openForWriting(uri).use { out -> repository.exportTo(id, out) }
            } catch (e: IOException) {
                // The picker made the file before anything was written: a half-written one left
                // in the folder would look like a project file that does not open.
                if (documents.delete(uri)) throw e
                _effects.send(ProjectsEffect.ShowMessage(ProjectsMessage.ExportFailedPartial))
                return@act
            }
            _effects.send(ProjectsEffect.ShowMessage(ProjectsMessage.Exported))
        }
    }

    fun requestImport() {
        viewModelScope.launch { _effects.send(ProjectsEffect.RequestImport) }
    }

    /** The file the user picked to import; null if they backed out. */
    fun onImportSource(uri: String?) {
        if (uri == null) return
        act(showWorking = true, failure = ProjectsMessage.ImportFailed) {
            val id = try {
                documents.openForReading(uri).use { input -> repository.importFrom(input) }
            } catch (e: InvalidProjectFileException) {
                val message = if (e.damaged) ProjectsMessage.DamagedProjectFile else ProjectsMessage.NotAProjectFile
                _effects.send(ProjectsEffect.ShowMessage(message))
                return@act
            }
            _effects.send(ProjectsEffect.OpenEditor(id))
        }
    }

    private fun act(
        showWorking: Boolean = false,
        failure: ProjectsMessage = ProjectsMessage.ActionFailed,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            if (showWorking) running.update { it + 1 }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProjectUnavailableException) {
                _effects.send(ProjectsEffect.ShowMessage(ProjectsMessage.ProjectUnavailable))
            } catch (_: IOException) {
                _effects.send(ProjectsEffect.ShowMessage(failure))
            } finally {
                if (showWorking) running.update { it - 1 }
            }
        }
    }

    private fun unavailable(id: String) =
        ProjectUnavailableException(id, ProjectUnavailableException.Reason.MISSING)

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val KEY_QUERY = "query"
        const val KEY_FILTER = "filter_choice"
        const val KEY_SORT = "sort"
        const val KEY_PENDING_EXPORT = "pending_export"
    }
}
