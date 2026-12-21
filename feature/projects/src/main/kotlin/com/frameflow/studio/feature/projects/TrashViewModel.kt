package com.frameflow.studio.feature.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.TRASH_RETENTION_MILLIS
import com.frameflow.studio.core.model.ProjectSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val DAY_MILLIS = 24L * 60 * 60 * 1_000

/** How long a deleted project waits in Recently deleted, in whole days. */
internal const val TRASH_RETENTION_DAYS: Int = (TRASH_RETENTION_MILLIS / DAY_MILLIS).toInt()

/** A project in Recently deleted and the whole days it has before it is deleted for good. */
data class TrashItem(val project: ProjectSummary, val daysLeft: Int)

data class TrashUiState(val loaded: Boolean = false, val items: List<TrashItem> = emptyList())

sealed interface TrashEffect {
    data class Restored(val name: String) : TrashEffect

    data object Failed : TrashEffect
}

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val repository: ProjectRepository,
    private val clock: Clock,
) : ViewModel() {

    val uiState: StateFlow<TrashUiState> = repository.observeTrash()
        .map { projects ->
            val now = clock.nowMillis()
            TrashUiState(loaded = true, items = projects.map { TrashItem(it, daysLeft(it, now)) })
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), TrashUiState())

    private val _effects = Channel<TrashEffect>(Channel.BUFFERED)
    val effects: Flow<TrashEffect> = _effects.receiveAsFlow()

    fun restore(id: String) = act {
        val name = repository.observeSummary(id).first()?.name ?: return@act
        repository.restoreFromTrash(id)
        _effects.send(TrashEffect.Restored(name))
    }

    fun deleteForever(id: String) = act { repository.deletePermanently(id) }

    fun emptyTrash() = act { repository.emptyTrash() }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                _effects.send(TrashEffect.Failed)
            }
        }
    }

    private fun daysLeft(project: ProjectSummary, nowMillis: Long): Int {
        val deletedAt = project.deletedAtMillis ?: return 0
        val left = deletedAt + TRASH_RETENTION_MILLIS - nowMillis
        return if (left <= 0) 0 else ((left + DAY_MILLIS - 1) / DAY_MILLIS).toInt()
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
