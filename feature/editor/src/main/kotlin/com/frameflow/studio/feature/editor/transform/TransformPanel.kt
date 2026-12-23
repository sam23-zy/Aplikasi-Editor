package com.frameflow.studio.feature.editor.transform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.degreesLabel
import com.frameflow.studio.feature.editor.percentLabel

/**
 * Transform for a main clip: the clip is zoomed, panned and turned within the frame on the preview
 * itself, so the panel says how, and shows how far it is zoomed and turned at the playhead. Reset
 * puts it back to filling the frame as it came, which [canReset] allows once it has moved.
 */
@Composable
internal fun TransformPanel(
    zoomPercent: Int,
    turnDegrees: Int,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    canReset: Boolean = true,
) {
    val colors = FrameflowTheme.colors
    val typography = FrameflowTheme.typography
    ToolPanel(
        title = stringResource(R.string.editor_tool_transform),
        onDone = onDone,
        modifier = modifier,
        onReset = onReset,
        canReset = canReset,
    ) {
        Text(text = stringResource(R.string.editor_transform_hint), style = typography.caption, color = colors.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xl)) {
            Readout(label = stringResource(R.string.editor_transform_zoom), value = percentLabel(zoomPercent / PERCENT))
            Readout(label = stringResource(R.string.editor_transform_turn), value = degreesLabel(turnDegrees))
        }
    }
}

/** A value under its name, read out together. */
@Composable
private fun Readout(label: String, value: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(text = label, style = FrameflowTheme.typography.caption, color = FrameflowTheme.colors.textTertiary)
        Text(text = value, style = FrameflowTheme.typography.bodyStrong, color = FrameflowTheme.colors.textPrimary)
    }
}

private const val PERCENT = 100f
