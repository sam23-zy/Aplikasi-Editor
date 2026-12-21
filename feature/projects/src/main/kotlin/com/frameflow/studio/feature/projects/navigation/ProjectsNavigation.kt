package com.frameflow.studio.feature.projects.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.projects.ProjectsScreen
import com.frameflow.studio.core.model.ProjectFilter
import kotlinx.serialization.Serializable

@Serializable
data class ProjectsRoute(val filter: ProjectFilter = ProjectFilter.ALL)

fun NavGraphBuilder.projectsScreen() {
    composable<ProjectsRoute> { ProjectsScreen() }
}
