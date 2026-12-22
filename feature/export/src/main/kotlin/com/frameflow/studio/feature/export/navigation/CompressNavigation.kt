package com.frameflow.studio.feature.export.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.export.CompressScreen
import com.frameflow.studio.feature.export.CompressViewModel
import kotlinx.serialization.Serializable

/** The Compress screen of the video at [uri]. */
@Serializable
data class CompressRoute(val uri: String)

fun NavController.navigateToCompress(uri: String, builder: NavOptionsBuilder.() -> Unit = {}) {
    navigate(CompressRoute(uri), builder)
}

fun NavGraphBuilder.compressScreen(onBack: () -> Unit) {
    composable<CompressRoute> { entry ->
        val route = entry.toRoute<CompressRoute>()
        val viewModel = hiltViewModel<CompressViewModel, CompressViewModel.Factory>(
            creationCallback = { factory -> factory.create(route.uri) },
        )
        CompressScreen(viewModel = viewModel, onBack = onBack)
    }
}
