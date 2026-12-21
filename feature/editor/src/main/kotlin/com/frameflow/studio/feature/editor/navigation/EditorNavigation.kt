package com.frameflow.studio.feature.editor.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.EditorScreen
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable

/** The project workspace. [importSkipped] picked items could not be read when the project was made. */
@Serializable
data class EditorRoute(val projectId: String, val importSkipped: Int = 0)

/**
 * Saved-state key a screen opened from the editor (the gallery adding or relinking) sets on
 * the editor's entry: how many picked items could not be read.
 */
const val IMPORT_SKIPPED_RESULT = "frameflow.import_skipped"

fun NavController.navigateToEditor(
    projectId: String,
    importSkipped: Int = 0,
    builder: NavOptionsBuilder.() -> Unit = {},
) {
    navigate(EditorRoute(projectId, importSkipped), builder)
}

/**
 * [onAddMedia] opens the gallery to add to the project; [onRelink] to replace an offline
 * asset with media of the same [MediaKind].
 */
fun NavGraphBuilder.editorScreen(
    onBack: () -> Unit,
    onAddMedia: (projectId: String) -> Unit,
    onRelink: (projectId: String, assetId: String, kind: MediaKind) -> Unit,
) {
    composable<EditorRoute> { entry ->
        val route = entry.toRoute<EditorRoute>()
        val viewModel = hiltViewModel<EditorViewModel, EditorViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        LaunchedEffect(entry, viewModel) {
            val results = entry.savedStateHandle
            results.getStateFlow<Int?>(IMPORT_SKIPPED_RESULT, null).filterNotNull().collect { skipped ->
                // Cleared rather than removed, so the next result reaches this same flow.
                results[IMPORT_SKIPPED_RESULT] = null
                viewModel.onMediaAdded(skipped)
            }
        }
        EditorScreen(
            viewModel = viewModel,
            onBack = onBack,
            onAddMedia = { onAddMedia(route.projectId) },
            onRelink = { assetId, kind -> onRelink(route.projectId, assetId, kind) },
        )
    }
}
