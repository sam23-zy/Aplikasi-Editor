package com.frameflow.studio.feature.templates

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfTopBar

@Composable
internal fun TemplatesScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        FfTopBar(title = stringResource(R.string.templates_title), large = true)
    }
}
