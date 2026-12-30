package com.frameflow.studio.feature.autoedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * "Auto Edit needs AI" (design §4.1): shown when there is no Gemini key and no Gemini Nano on this
 * phone, in place of the gallery or of Setup. [onConnectGemini] opens Settings › AI providers.
 */
@Composable
fun NeedsAiContent(onConnectGemini: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    Column(
        modifier
            .testTag("auto_edit_needs_ai")
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.lg),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.auto_edit_needs_ai),
            modifier = Modifier.semantics { heading() },
            style = FrameflowTheme.typography.heading,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.sm))
        Text(
            text = stringResource(R.string.auto_edit_needs_ai_message),
            style = FrameflowTheme.typography.body,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.xl))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FfButton(
                text = stringResource(R.string.auto_edit_connect_gemini),
                onClick = onConnectGemini,
                modifier = Modifier.weight(1f).testTag("auto_edit_connect_gemini"),
            )
            Spacer(Modifier.padding(start = FrameflowTheme.spacing.md))
            FfButton(
                text = stringResource(R.string.auto_edit_close),
                onClick = onClose,
                style = FfButtonStyle.Ghost,
            )
        }
    }
}
