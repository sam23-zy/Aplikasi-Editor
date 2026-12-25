package com.frameflow.studio.feature.aistudio.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.aistudio.speech.SpeechToTextScreen
import kotlinx.serialization.Serializable

@Serializable
data object SpeechToTextRoute

/** Speech to text, over the screen it was opened from. */
fun NavController.navigateToSpeechToText() = navigate(SpeechToTextRoute) { launchSingleTop = true }

/** Speech to text; Back goes to [onBack]; [onOpenAiProviders] opens Settings › AI providers, for a Groq key. */
fun NavGraphBuilder.speechToTextScreen(onBack: () -> Unit, onOpenAiProviders: () -> Unit) {
    composable<SpeechToTextRoute> {
        SpeechToTextScreen(viewModel = hiltViewModel(), onBack = onBack, onOpenAiProviders = onOpenAiProviders)
    }
}
