package com.frameflow.studio.feature.projects.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.core.model.ProjectFilter
import com.frameflow.studio.feature.projects.ProjectsScreen
import com.frameflow.studio.feature.projects.ProjectsViewModel
import com.frameflow.studio.feature.projects.TrashScreen
import kotlinx.serialization.Serializable

/** The Projects tab, starting on [filter]. */
@Serializable
data class ProjectsRoute(val filter: ProjectFilter = ProjectFilter.ALL)

/** Recently deleted: projects waiting to be restored or deleted for good. */
@Serializable
data object TrashRoute

fun NavController.navigateToTrash() {
    navigate(TrashRoute) { launchSingleTop = true }
}

/** [onNewVideo] is offered while there are no projects. */
fun NavGraphBuilder.projectsScreen(
    onOpenProject: (projectId: String) -> Unit,
    onNewVideo: () -> Unit,
    onOpenTrash: () -> Unit,
) {
    composable<ProjectsRoute> { entry ->
        val route = entry.toRoute<ProjectsRoute>()
        val viewModel = hiltViewModel<ProjectsViewModel, ProjectsViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        ProjectsScreen(
            viewModel = viewModel,
            onOpenProject = onOpenProject,
            onNewVideo = onNewVideo,
            onOpenTrash = onOpenTrash,
        )
    }
}

fun NavGraphBuilder.trashScreen(onBack: () -> Unit) {
    composable<TrashRoute> { TrashScreen(viewModel = hiltViewModel(), onBack = onBack) }
}
