package com.frameflow.studio.feature.aistudio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.ai.AiCatalogRepository
import com.frameflow.studio.core.model.ai.AiCategory
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** The features of one [category], in catalogue order. */
data class AiGroup(val category: AiCategory, val features: List<AiFeatureState>)

data class AiStudioUiState(
    /** False until the catalogue has been read, so nothing claims "none" at launch. */
    val loaded: Boolean = false,
    /** The status shown, or null for all. */
    val filter: AiFeatureStatus? = null,
    /** How many features have each status, whatever the filter. */
    val counts: Map<AiFeatureStatus, Int> = emptyMap(),
    /** The features that pass [filter], grouped; categories left with none are dropped. */
    val groups: List<AiGroup> = emptyList(),
) {
    val total: Int get() = counts.values.sum()

    /** The statuses offered as filters and explained in the legend: those at least one feature has. */
    val shownStatuses: List<AiFeatureStatus> get() = AiFeatureStatus.entries.filter { (counts[it] ?: 0) > 0 }
}

/** What AI Studio shows for [features] when only [filter] (or everything, for null) is wanted. */
internal fun aiStudioState(features: List<AiFeatureState>, filter: AiFeatureStatus?): AiStudioUiState {
    val counts = AiFeatureStatus.entries.associateWith { status -> features.count { it.status == status } }
    val shown = features.filter { filter == null || it.status == filter }
    val groups = AiCategory.entries.mapNotNull { category ->
        shown.filter { it.id.category == category }.takeIf { it.isNotEmpty() }?.let { AiGroup(category, it) }
    }
    return AiStudioUiState(loaded = true, filter = filter, counts = counts, groups = groups)
}

@HiltViewModel
class AiStudioViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    catalogue: AiCatalogRepository,
) : ViewModel() {

    val uiState: StateFlow<AiStudioUiState> = combine(
        catalogue.features,
        savedState.getStateFlow<AiFeatureStatus?>(KEY_FILTER, null),
    ) { features, filter -> aiStudioState(features, filter) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            AiStudioUiState(filter = savedState[KEY_FILTER]),
        )

    /** Shows only features with [status]; null shows them all. */
    fun setFilter(status: AiFeatureStatus?) {
        savedState[KEY_FILTER] = status
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val KEY_FILTER = "status_filter"
    }
}
