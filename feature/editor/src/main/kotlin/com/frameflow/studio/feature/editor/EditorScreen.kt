package com.frameflow.studio.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** Stand-in until the workspace lands in Task 12; nothing links here before then. */
@Composable
internal fun EditorScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(FrameflowTheme.colors.canvas)) {
        FfTopBar(title = null, onBack = onBack)
    }
}
