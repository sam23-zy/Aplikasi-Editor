package com.frameflow.studio.feature.autoedit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.autoedit.AutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** The gate before Auto Edit's gallery: the AIs that can make the edit, null until they are known. */
@HiltViewModel
internal class AutoEditStartViewModel @Inject constructor(availability: AutoEditAvailability) : ViewModel() {
    val engines: StateFlow<AutoEditEngines?> =
        availability.engines.stateIn<AutoEditEngines?>(viewModelScope, SharingStarted.Eagerly, null)
}
