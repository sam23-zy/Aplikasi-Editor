package com.frameflow.studio.feature.aistudio.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.feature.aistudio.AiStudioScreen
import kotlinx.serialization.Serializable

@Serializable
data object AiStudioRoute

/**
 * AI Studio; a tap on an available feature in [opens] goes to [onOpenFeature], a tap on a feature
 * that waits for a key goes to [onOpenAiProviders] with that feature, and no other row can be
 * tapped.
 */
fun NavGraphBuilder.aiStudioScreen(opens: Set<AiFeatureId>, onOpenFeature: (AiFeatureId) -> Unit, onOpenAiProviders: (AiFeatureId) -> Unit) {
    composable<AiStudioRoute> {
        AiStudioScreen(viewModel = hiltViewModel(), opens = opens, onOpenFeature = onOpenFeature, onOpenAiProviders = onOpenAiProviders)
    }
}
