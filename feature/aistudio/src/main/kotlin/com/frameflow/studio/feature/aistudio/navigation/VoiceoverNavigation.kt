package com.frameflow.studio.feature.aistudio.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.aistudio.voice.VoiceoverScreen
import kotlinx.serialization.Serializable

@Serializable
data object VoiceoverRoute

/** Voiceover, over the screen it was opened from. */
fun NavController.navigateToVoiceover() = navigate(VoiceoverRoute) { launchSingleTop = true }

/** Voiceover; Back goes to [onBack]. */
fun NavGraphBuilder.voiceoverScreen(onBack: () -> Unit) {
    composable<VoiceoverRoute> { VoiceoverScreen(viewModel = hiltViewModel(), onBack = onBack) }
}
