package com.frameflow.studio.feature.aistudio.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.aistudio.generate.ImageScreen
import com.frameflow.studio.feature.aistudio.generate.MusicScreen
import com.frameflow.studio.feature.aistudio.generate.VideoScreen
import com.frameflow.studio.feature.aistudio.generate.VideoViewModel
import kotlinx.serialization.Serializable

/** Image generation. */
@Serializable
data object ImageGenerationRoute

/** Music generation. */
@Serializable
data object MusicGenerationRoute

/** Video generation; [fromPhoto] starts it from a photo (Photo to video). */
@Serializable
data class VideoGenerationRoute(val fromPhoto: Boolean)

/** Image generation, over the screen it was opened from. */
fun NavController.navigateToImageGeneration() = navigate(ImageGenerationRoute) { launchSingleTop = true }

/** Music generation, over the screen it was opened from. */
fun NavController.navigateToMusicGeneration() = navigate(MusicGenerationRoute) { launchSingleTop = true }

/** Photo to video ([fromPhoto]) or Video generation, over the screen it was opened from. */
fun NavController.navigateToVideoGeneration(fromPhoto: Boolean) = navigate(VideoGenerationRoute(fromPhoto)) { launchSingleTop = true }

/**
 * Image generation; Back goes to [onBack], a picture opened as a project to [onOpenProject], and
 * Add key to [onOpenAiProviders].
 */
fun NavGraphBuilder.imageGenerationScreen(onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenAiProviders: () -> Unit) {
    composable<ImageGenerationRoute> {
        ImageScreen(viewModel = hiltViewModel(), onBack = onBack, onOpenProject = onOpenProject, onOpenAiProviders = onOpenAiProviders)
    }
}

/** Music generation; Back goes to [onBack], and Add key to [onOpenAiProviders]. */
fun NavGraphBuilder.musicGenerationScreen(onBack: () -> Unit, onOpenAiProviders: () -> Unit) {
    composable<MusicGenerationRoute> {
        MusicScreen(viewModel = hiltViewModel(), onBack = onBack, onOpenAiProviders = onOpenAiProviders)
    }
}

/**
 * Photo to video and Video generation; Back goes to [onBack], a video opened as a project to
 * [onOpenProject], and Add key to [onOpenAiProviders].
 */
fun NavGraphBuilder.videoGenerationScreen(onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenAiProviders: () -> Unit) {
    composable<VideoGenerationRoute> { entry ->
        val route = entry.toRoute<VideoGenerationRoute>()
        val viewModel = hiltViewModel<VideoViewModel, VideoViewModel.Factory>(
            creationCallback = { factory -> factory.create(route.fromPhoto) },
        )
        VideoScreen(viewModel = viewModel, onBack = onBack, onOpenProject = onOpenProject, onOpenAiProviders = onOpenAiProviders)
    }
}
