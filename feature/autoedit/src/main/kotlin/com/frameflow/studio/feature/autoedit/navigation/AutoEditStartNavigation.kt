package com.frameflow.studio.feature.autoedit.navigation

import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.dialog
import com.frameflow.studio.feature.autoedit.AutoEditStart
import com.frameflow.studio.feature.autoedit.AutoEditStartViewModel
import kotlinx.serialization.Serializable

/** The gate before Auto Edit's gallery, over the screen it is opened from: Home or AI Studio. */
@Serializable
data object AutoEditStartRoute

fun NavController.navigateToAutoEditStart() {
    navigate(AutoEditStartRoute) { launchSingleTop = true }
}

/**
 * The gate: [onPick] opens Auto Edit's gallery in its place when an AI can make the edit;
 * otherwise it says Auto Edit needs AI, and [onConnectGemini] opens Settings › AI providers at
 * Gemini, in its place, while [onClose] leaves it.
 */
fun NavGraphBuilder.autoEditStartDialog(onPick: () -> Unit, onConnectGemini: () -> Unit, onClose: () -> Unit) {
    dialog<AutoEditStartRoute> {
        val viewModel = hiltViewModel<AutoEditStartViewModel>()
        val engines by viewModel.engines.collectAsStateWithLifecycle()
        AutoEditStart(engines = engines, onPick = onPick, onConnectGemini = onConnectGemini, onClose = onClose)
    }
}
