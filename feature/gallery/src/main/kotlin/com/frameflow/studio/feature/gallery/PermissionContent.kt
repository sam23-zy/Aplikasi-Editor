package com.frameflow.studio.feature.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * Shown while the app may not read the media library: why it asks, the way to allow it (or to
 * Settings once Android stops asking), and the system picker, which needs no permission.
 */
@Composable
internal fun PermissionContent(
    blocked: Boolean,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    onUseSystemPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = spacing.xxl, vertical = spacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FfIconImage(FfIcons.Image, null, Modifier.size(40.dp), tint = colors.textTertiary)
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.gallery_permission_title),
            modifier = Modifier.semantics { heading() },
            style = FrameflowTheme.typography.heading,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(if (blocked) R.string.gallery_permission_blocked else R.string.gallery_permission_message),
            style = FrameflowTheme.typography.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.xl))
        if (blocked) {
            FfButton(stringResource(R.string.gallery_permission_settings), onOpenSettings)
        } else {
            FfButton(stringResource(R.string.gallery_permission_allow), onAllow)
        }
        Spacer(Modifier.height(spacing.sm))
        FfButton(
            text = stringResource(R.string.gallery_use_system_picker),
            onClick = onUseSystemPicker,
            style = FfButtonStyle.Ghost,
        )
    }
}
