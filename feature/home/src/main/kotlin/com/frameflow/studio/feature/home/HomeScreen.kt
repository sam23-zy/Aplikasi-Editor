package com.frameflow.studio.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

@Composable
internal fun HomeScreen(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.home_wordmark),
            style = FrameflowTheme.typography.wordmark,
            modifier = Modifier.semantics { heading() },
        )
    }
}
