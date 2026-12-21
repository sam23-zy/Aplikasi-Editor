package com.frameflow.studio.feature.aistudio.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.aistudio.AiStudioScreen
import kotlinx.serialization.Serializable

@Serializable
data object AiStudioRoute

fun NavGraphBuilder.aiStudioScreen() {
    composable<AiStudioRoute> { AiStudioScreen(viewModel = hiltViewModel()) }
}
