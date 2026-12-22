package com.frameflow.studio.feature.home.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.home.HomeQuickTool
import com.frameflow.studio.feature.home.HomeScreen
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

/**
 * [onOpenProject] opens a project in the editor; after an import from files, [importSkipped]
 * says how many picked files could not be read.
 */
fun NavGraphBuilder.homeScreen(
    onNewVideo: () -> Unit,
    onNewPhoto: () -> Unit,
    onOpenProject: (projectId: String, importSkipped: Int) -> Unit,
    onSeeAllProjects: () -> Unit,
    onOpenDrafts: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onQuickTool: (HomeQuickTool) -> Unit,
) {
    composable<HomeRoute> {
        HomeScreen(
            viewModel = hiltViewModel(),
            onNewVideo = onNewVideo,
            onNewPhoto = onNewPhoto,
            onOpenProject = onOpenProject,
            onSeeAllProjects = onSeeAllProjects,
            onOpenDrafts = onOpenDrafts,
            onOpenTemplates = onOpenTemplates,
            onOpenAiStudio = onOpenAiStudio,
            onQuickTool = onQuickTool,
        )
    }
}
