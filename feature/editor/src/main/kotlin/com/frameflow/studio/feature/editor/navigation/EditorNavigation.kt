package com.frameflow.studio.feature.editor.navigation

import androidx.annotation.Keep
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

/**
 * The project workspace. [importSkipped] picked items could not be read when the project was made;
 * [startTool] is the Home quick tool it was made for.
 */
@Serializable
data class EditorRoute(val projectId: String, val importSkipped: Int = 0, val startTool: EditorStartTool? = null)

/**
 * How a project made by a Home quick tool opens: its clip selected with the trim handles out, and
 * for [SPEED] the Speed panel open too. Kept by name because navigation looks route enums up by
 * class name.
 */
@Keep
enum class EditorStartTool { TRIM, SPEED }

/**
 * Saved-state key a screen opened from the editor (the gallery adding or relinking) sets on
 * the editor's entry: how many picked items could not be read.
 */
const val IMPORT_SKIPPED_RESULT = "frameflow.import_skipped"

/**
 * Saved-state key the music picker's result is set under on the editor's entry: an
 * `ArrayList<String>` of the picked sound's URI and the asset it relinks, or "" when it adds.
 */
const val AUDIO_PICK_RESULT = "frameflow.audio_pick"

fun NavController.navigateToEditor(
    projectId: String,
    importSkipped: Int = 0,
    startTool: EditorStartTool? = null,
    builder: NavOptionsBuilder.() -> Unit = {},
) {
    navigate(EditorRoute(projectId, importSkipped, startTool), builder)
}

/**
 * [onAddMedia] opens the gallery to add to the project; [onRelink] to replace an offline
 * asset with media of the same [MediaKind]; [onExport] opens the project's Export screen.
 */
fun NavGraphBuilder.editorScreen(
    onBack: () -> Unit,
    onAddMedia: (projectId: String) -> Unit,
    onRelink: (projectId: String, assetId: String, kind: MediaKind) -> Unit,
    onAddLayers: (projectId: String) -> Unit,
    onExport: (projectId: String) -> Unit,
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
            onAddLayers = { onAddLayers(route.projectId) },
            onExport = { onExport(route.projectId) },
        )
    }
}
