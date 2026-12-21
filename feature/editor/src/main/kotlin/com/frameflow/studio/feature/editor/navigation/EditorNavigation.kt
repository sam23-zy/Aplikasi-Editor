package com.frameflow.studio.feature.editor.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.editor.EditorScreen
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

fun NavGraphBuilder.editorScreen(onBack: () -> Unit) {
    composable<EditorRoute> { EditorScreen(onBack) }
}
