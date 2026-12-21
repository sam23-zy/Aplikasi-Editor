package com.frameflow.studio.feature.aistudio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfTopBar

@Composable
internal fun AiStudioScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        FfTopBar(title = stringResource(R.string.ai_studio_title), large = true)
    }
}
