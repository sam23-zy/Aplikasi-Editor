package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

@Composable
fun FfEmptyState(
    icon: FfIcon,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = FrameflowTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = FrameflowTheme.spacing.xxl, vertical = FrameflowTheme.spacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FfIconImage(icon, null, Modifier.size(36.dp), tint = colors.textTertiary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = FrameflowTheme.typography.bodyStrong, color = colors.textPrimary, textAlign = TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            FfButton(text = actionLabel, onClick = onAction, style = FfButtonStyle.Secondary, compact = true)
        }
    }
}
