package com.frameflow.studio.feature.autoedit

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/** The Auto Edit screen. Only its navigation for now; its preview, options and buttons follow. */
@Composable
internal fun AutoEditScreen(
    viewModel: AutoEditViewModel,
    onBack: () -> Unit,
    onOpenEditor: (projectId: String) -> Unit,
    onOpenExport: (projectId: String) -> Unit,
    onPickMusic: () -> Unit,
) {
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AutoEditEffect.OpenEditor -> onOpenEditor(effect.projectId)
                is AutoEditEffect.OpenExport -> onOpenExport(effect.projectId)
                AutoEditEffect.PickMusic -> onPickMusic()
                is AutoEditEffect.ShowMessage -> Unit
            }
        }
    }
    BackHandler(onBack = onBack)
}
