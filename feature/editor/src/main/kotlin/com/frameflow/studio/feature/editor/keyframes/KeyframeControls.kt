package com.frameflow.studio.feature.editor.keyframes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.feature.editor.R

/**
 * ◆ by the preview's time: outlined, it adds a keyframe at the playhead with where the item is
 * now; filled, on a keyframe, it takes that one away. On a keyframe a chip beside it says how the
 * motion eases on from there, and a tap switches it between Smooth and Linear.
 */
@Composable
internal fun KeyframeControls(state: KeyframesUi, onToggle: () -> Unit, onEasing: (Easing) -> Unit, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val easing = state.atPlayhead
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (easing != null) {
            // The easing in effect from this keyframe; a tap switches it.
            FfChip(
                text = stringResource(if (easing == Easing.SMOOTH) R.string.editor_keyframe_smooth else R.string.editor_keyframe_linear),
                selected = true,
                onClick = { onEasing(if (easing == Easing.SMOOTH) Easing.LINEAR else Easing.SMOOTH) },
            )
        }
        FfIconButton(
            icon = if (easing != null) FfIcons.KeyframeSet else FfIcons.Keyframe,
            contentDescription = stringResource(if (easing != null) R.string.editor_keyframe_remove else R.string.editor_keyframe_add),
            onClick = onToggle,
            enabled = state.canToggle,
            tint = if (easing != null) colors.accent else colors.textPrimary,
        )
    }
}
