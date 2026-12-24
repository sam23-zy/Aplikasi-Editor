package com.frameflow.studio.feature.autoedit.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.autoedit.AutoEditScreen
import com.frameflow.studio.feature.autoedit.AutoEditViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable

/**
 * Auto Edit of the picked [uris], in the order picked. [dates] are their dates taken from the
 * gallery, one per item, in milliseconds; 0 where it is not known.
 */
@Serializable
data class AutoEditRoute(val uris: List<String>, val dates: List<Long>)

/**
 * Saved-state key the music picker sets on Auto Edit's entry: an `ArrayList<String>` of the
 * picked song's URI and its name.
 */
const val AUTO_EDIT_MUSIC_RESULT = "auto_edit_music_result"

fun NavController.navigateToAutoEdit(uris: List<String>, dates: List<Long>, builder: NavOptionsBuilder.() -> Unit = {}) {
    navigate(AutoEditRoute(uris, dates), builder)
}

/**
 * [onOpenEditor] opens a saved project in the editor and [onOpenExport] opens its export screen
 * over the editor; [onPickMusic] opens the music picker to answer with [AUTO_EDIT_MUSIC_RESULT].
 */
fun NavGraphBuilder.autoEditScreen(
    onBack: () -> Unit,
    onOpenEditor: (projectId: String) -> Unit,
    onOpenExport: (projectId: String) -> Unit,
    onPickMusic: () -> Unit,
) {
    composable<AutoEditRoute> { entry ->
        val route = entry.toRoute<AutoEditRoute>()
        val viewModel = hiltViewModel<AutoEditViewModel, AutoEditViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        LaunchedEffect(entry, viewModel) {
            val results = entry.savedStateHandle
            results.getStateFlow<ArrayList<String>?>(AUTO_EDIT_MUSIC_RESULT, null).filterNotNull().collect { picked ->
                // Cleared rather than removed, so the next result reaches this same flow.
                results[AUTO_EDIT_MUSIC_RESULT] = null
                val uri = picked.getOrNull(0) ?: return@collect
                viewModel.onMusicPicked(uri, picked.getOrNull(1).orEmpty())
            }
        }
        AutoEditScreen(
            viewModel = viewModel,
            onBack = onBack,
            onOpenEditor = onOpenEditor,
            onOpenExport = onOpenExport,
            onPickMusic = onPickMusic,
        )
    }
}
