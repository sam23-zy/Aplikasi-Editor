package com.frameflow.studio.feature.export.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.export.ExportScreen
import com.frameflow.studio.feature.export.ExportViewModel
import kotlinx.serialization.Serializable

/** The Export screen of a project. */
@Serializable
data class ExportRoute(val projectId: String)

fun NavController.navigateToExport(projectId: String) {
    navigate(ExportRoute(projectId))
}

fun NavGraphBuilder.exportScreen(onBack: () -> Unit) {
    composable<ExportRoute> { entry ->
        val route = entry.toRoute<ExportRoute>()
        val viewModel = hiltViewModel<ExportViewModel, ExportViewModel.Factory>(
            creationCallback = { factory -> factory.create(route.projectId) },
        )
        ExportScreen(viewModel = viewModel, onBack = onBack)
    }
}
