package com.frameflow.studio.feature.aistudio.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.aistudio.generate.ImageScreen
import kotlinx.serialization.Serializable

/** Image generation. */
@Serializable
data object ImageRoute

/** Music generation. */
@Serializable
data object MusicRoute

/** Video generation; [fromPhoto] starts it from a photo (Photo to video). */
@Serializable
data class VideoRoute(val fromPhoto: Boolean)

/** Image generation, over the screen it was opened from. */
fun NavController.navigateToImage() = navigate(ImageRoute) { launchSingleTop = true }

/**
 * Image generation; Back goes to [onBack], a picture opened as a project to [onOpenProject], and
 * Add key to [onOpenAiProviders].
 */
fun NavGraphBuilder.imageScreen(onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenAiProviders: () -> Unit) {
    composable<ImageRoute> {
        ImageScreen(viewModel = hiltViewModel(), onBack = onBack, onOpenProject = onOpenProject, onOpenAiProviders = onOpenAiProviders)
    }
}
