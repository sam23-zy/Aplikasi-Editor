package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.ai.cloud.photo.UpscaleRules
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.report.ReportButton
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.UpscaleUi
import kotlin.math.min
import com.frameflow.studio.core.ui.R as CoreUiR

/**
 * The Upscale tool: 2× or 4×, the size the photo goes from and to, and Upscale. A photo the
 * fast upscaler does not take says why in its place; without a Stability AI key, a line says
 * where to add it.
 */
@Composable
internal fun UpscalePanel(
    upscale: UpscaleUi,
    onFactor: (Int) -> Unit,
    onUpscale: () -> Unit,
    onAddKey: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    ToolPanel(title = stringResource(R.string.editor_tool_upscale), onDone = onDone, modifier = modifier) {
        if (!upscale.allowed) {
            val small = min(upscale.width, upscale.height) < UpscaleRules.FAST_SIDES.first
            Text(
                text = stringResource(
                    if (small) R.string.photo_upscale_too_small else R.string.photo_upscale_too_large,
                    upscale.width,
                    upscale.height,
                ),
                style = FrameflowTheme.typography.bodySmall,
                color = FrameflowTheme.colors.textSecondary,
            )
            // Bigger already, the photo is often too large to make bigger again; it can still be reported.
            if (upscale.isResult) ReportButton(UPSCALE_REPORT)
            return@ToolPanel
        }
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            for (factor in FACTORS) {
                FfChip(
                    text = stringResource(R.string.photo_upscale_factor, factor),
                    selected = upscale.factor == factor,
                    onClick = { onFactor(factor) },
                )
            }
        }
        Text(
            text = stringResource(R.string.photo_upscale_sizes, upscale.width, upscale.height, upscale.resultWidth, upscale.resultHeight),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
        )
        Text(
            text = stringResource(CoreUiR.string.cloud_uses, AiProviderId.STABILITY.displayName),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
        )
        if (upscale.key == KeyState.SAVED) {
            FfButton(
                text = stringResource(R.string.photo_upscale_action),
                onClick = onUpscale,
                style = FfButtonStyle.Primary,
                compact = true,
            )
        } else {
            AddKeyLine(AiProviderId.STABILITY, onOpenAiProviders = onAddKey, state = upscale.key, inset = false)
        }
        if (upscale.isResult) ReportButton(UPSCALE_REPORT)
    }
}

/** What a report of a photo made bigger names. */
private val UPSCALE_REPORT = ReportSubject(ReportFeature.UPSCALE, AiProviderId.STABILITY.displayName, "Fast Upscaler", prompt = null)

private val FACTORS = listOf(2, 4)
