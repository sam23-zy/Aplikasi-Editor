package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.cloud.photo.UpscaleRules
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.report.ReportButton
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import com.frameflow.studio.feature.editor.EnhanceUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.core.ui.R as CoreUiR

/**
 * The Enhance tool: detail restored with as little change as it can, an optional description of
 * the photo (at most 1000 characters), and Enhance. A photo the conservative upscaler does not
 * take says why in its place; without a Stability AI key, a line says where to add it.
 */
@Composable
internal fun EnhancePanel(
    enhance: EnhanceUi,
    onDescription: (String) -> Unit,
    onEnhance: () -> Unit,
    onAddKey: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    ToolPanel(title = stringResource(R.string.editor_tool_enhance), onDone = onDone, modifier = modifier) {
        if (!enhance.allowed) {
            Text(
                text = stringResource(R.string.photo_enhance_refused),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            if (enhance.isResult) ReportButton(ENHANCE_REPORT)
            return@ToolPanel
        }
        Text(
            text = stringResource(R.string.photo_enhance_hint),
            style = FrameflowTheme.typography.caption,
            color = colors.textSecondary,
        )
        val label = stringResource(R.string.photo_enhance_description)
        BasicTextField(
            value = enhance.description,
            onValueChange = { onDescription(it.take(UpscaleRules.MAX_DESCRIPTION)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = FrameflowTheme.spacing.sm, end = FrameflowTheme.spacing.sm)
                .testTag("enhance_description")
                .semantics { contentDescription = label }
                .background(colors.surface1, FrameflowTheme.shapes.medium)
                .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                .padding(12.dp),
            textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            minLines = 1,
            maxLines = 3,
            decorationBox = { field ->
                Box {
                    if (enhance.description.isEmpty()) Text(label, style = FrameflowTheme.typography.body, color = colors.textTertiary)
                    field()
                }
            },
        )
        Text(
            text = stringResource(CoreUiR.string.cloud_uses, AiProviderId.STABILITY.displayName),
            modifier = Modifier.padding(top = FrameflowTheme.spacing.sm),
            style = FrameflowTheme.typography.caption,
            color = colors.textSecondary,
        )
        if (enhance.key == KeyState.SAVED) {
            FfButton(
                text = stringResource(R.string.photo_enhance_action),
                onClick = onEnhance,
                style = FfButtonStyle.Primary,
                compact = true,
            )
        } else {
            AddKeyLine(AiProviderId.STABILITY, onOpenAiProviders = onAddKey, state = enhance.key, inset = false)
        }
        if (enhance.isResult) ReportButton(ENHANCE_REPORT)
    }
}

/**
 * What a report of an enhanced photo names. The description is left out: it says what the photo
 * shows, which the report form asks for in the person's own words.
 */
private val ENHANCE_REPORT = ReportSubject(ReportFeature.ENHANCE, AiProviderId.STABILITY.displayName, "Conservative Upscaler", prompt = null)
