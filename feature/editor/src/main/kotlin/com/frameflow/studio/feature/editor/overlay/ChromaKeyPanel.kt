package com.frameflow.studio.feature.editor.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SwitchRow
import com.frameflow.studio.feature.editor.ToolPanel

/**
 * An overlay's chroma key. The switch keys out green ([ChromaKey]'s defaults) or takes the key
 * away. With a key: its colour, the eyedropper that picks another from the overlay on the stage
 * ([picking] while it is out, the button again putting it away), and Strength, Softness and Spill
 * in whole percent, each given to [onKey] on release. Reset puts the defaults back.
 */
@Composable
internal fun ChromaKeyPanel(
    key: ChromaKey?,
    picking: Boolean,
    onKey: (ChromaKey?) -> Unit,
    onPick: (Boolean) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    ToolPanel(
        title = stringResource(R.string.editor_tool_chroma_key),
        onDone = onDone,
        onReset = { onKey(ChromaKey()) },
        canReset = key != null && key != ChromaKey(),
        modifier = modifier,
    ) {
        SwitchRow(
            text = stringResource(R.string.editor_chroma_on),
            checked = key != null,
            onCheckedChange = { on -> onKey(if (on) ChromaKey() else null) },
        )
        if (key != null) {
            Column(
                Modifier
                    .heightIn(max = PANEL_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                    KeyColour(key.colorArgb)
                    FfButton(
                        text = stringResource(R.string.editor_chroma_pick),
                        onClick = { onPick(!picking) },
                        style = if (picking) FfButtonStyle.Primary else FfButtonStyle.Secondary,
                        icon = FfIcons.PickColour,
                        compact = true,
                    )
                }
                if (picking) {
                    Text(
                        text = stringResource(R.string.editor_chroma_pick_hint),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = FrameflowTheme.typography.caption,
                        color = FrameflowTheme.colors.textSecondary,
                    )
                }
                PercentSlider(stringResource(R.string.editor_chroma_strength), key.strength) { onKey(key.copy(strength = it)) }
                PercentSlider(stringResource(R.string.editor_chroma_softness), key.softness) { onKey(key.copy(softness = it)) }
                PercentSlider(stringResource(R.string.editor_chroma_spill), key.spill) { onKey(key.copy(spill = it)) }
            }
        }
    }
}

/** The colour being keyed out, as a swatch. */
@Composable
private fun KeyColour(argb: Int) {
    Box(
        Modifier
            .size(SWATCH_SIZE)
            .clip(CircleShape)
            .background(Color(argb))
            .border(1.dp, FrameflowTheme.colors.hairline, CircleShape),
    )
}

private val SWATCH_SIZE = 28.dp

/** The height a keying panel's controls scroll within, so the preview keeps its room. */
internal val PANEL_MAX_HEIGHT = 208.dp
