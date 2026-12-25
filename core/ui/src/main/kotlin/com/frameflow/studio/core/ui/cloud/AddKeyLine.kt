package com.frameflow.studio.core.ui.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.R

/**
 * Where a cloud feature would be: the provider needs a key first, or its key entered again
 * ([state] [KeyState.ENTER_AGAIN]), and a way to Settings › AI providers. [inset] keeps the
 * screen's side margins; a panel with margins of its own leaves them out.
 */
@Composable
fun AddKeyLine(
    provider: AiProviderId,
    onOpenAiProviders: () -> Unit,
    modifier: Modifier = Modifier,
    state: KeyState = KeyState.NOT_SET,
    inset: Boolean = true,
) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier.fillMaxWidth().padding(horizontal = if (inset) spacing.screen else 0.dp, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = stringResource(
                if (state == KeyState.ENTER_AGAIN) R.string.cloud_error_enter_key_again else R.string.cloud_error_no_key,
                provider.displayName,
            ),
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textSecondary,
        )
        FfButton(
            text = stringResource(R.string.cloud_add_key),
            onClick = onOpenAiProviders,
            style = FfButtonStyle.Secondary,
            compact = true,
        )
    }
}
