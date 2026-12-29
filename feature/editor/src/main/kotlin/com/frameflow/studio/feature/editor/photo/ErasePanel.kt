package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
import com.frameflow.studio.feature.editor.EraseUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.text.TextSlider
import kotlin.math.roundToInt
import com.frameflow.studio.core.ui.R as CoreUiR

/**
 * The Erase tool: what is brushed on the photo is removed by Stability AI. The brush or the eraser,
 * which takes the brush off; Clear takes every stroke off; Size sets how wide the next strokes are.
 * Remove appears once something is brushed and there is a Stability AI key; without one, a line
 * says where to add it.
 */
@Composable
internal fun ErasePanel(
    erase: EraseUi,
    onEraser: (Boolean) -> Unit,
    onSize: (Float) -> Unit,
    onClear: () -> Unit,
    onRemove: () -> Unit,
    onAddKey: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    ToolPanel(title = stringResource(R.string.editor_tool_erase), onDone = onDone, modifier = modifier) {
        Text(
            text = stringResource(R.string.photo_erase_hint),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                FfChip(text = stringResource(R.string.photo_erase_brush), selected = !erase.eraser, onClick = { onEraser(false) })
                FfChip(text = stringResource(R.string.photo_erase_eraser), selected = erase.eraser, onClick = { onEraser(true) })
            }
            Spacer(Modifier.weight(1f))
            FfButton(
                text = stringResource(R.string.photo_erase_clear),
                onClick = onClear,
                style = FfButtonStyle.Ghost,
                compact = true,
                enabled = erase.strokes.isNotEmpty(),
            )
        }
        TextSlider(
            key = "erase_size",
            label = stringResource(R.string.photo_erase_size),
            committed = erase.radius,
            range = EraseUi.MIN_RADIUS..EraseUi.MAX_RADIUS,
            valueText = { (it * SIZE_STEPS).roundToInt().toString() },
            preview = onSize,
            commit = onSize,
        )
        Text(
            text = stringResource(CoreUiR.string.cloud_uses, AiProviderId.STABILITY.displayName),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
        )
        if (erase.key == KeyState.SAVED) {
            if (erase.brushed) {
                FfButton(
                    text = stringResource(R.string.photo_erase_remove),
                    onClick = onRemove,
                    style = FfButtonStyle.Primary,
                    compact = true,
                )
            }
        } else {
            AddKeyLine(AiProviderId.STABILITY, onOpenAiProviders = onAddKey, state = erase.key, inset = false)
        }
        if (erase.isResult) ReportButton(ERASE_REPORT)
    }
}

/** What a report of an erased photo names; nothing the person typed is sent with it. */
private val ERASE_REPORT = ReportSubject(ReportFeature.ERASE, AiProviderId.STABILITY.displayName, "Erase", prompt = null)

/** The size shown is the radius in hundredths of the photo's long side: 1 to 10. */
private const val SIZE_STEPS = 100f
