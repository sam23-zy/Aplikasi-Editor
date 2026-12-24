package com.frameflow.studio.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FF_DIMMED_ALPHA
import com.frameflow.studio.core.designsystem.component.FfTag
import com.frameflow.studio.core.designsystem.component.FfTagStyle
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * The tools row on Home, in order. A tool with [arrivesInPhase] is not built yet: it is shown
 * dimmed with a "Soon" tag, and a tap says which phase brings it.
 */
internal enum class HomeTool(@param:StringRes val label: Int, val icon: FfIcon, val arrivesInPhase: Int? = null) {
    IMPORT(R.string.home_tool_import, FfIcons.FileOpen),
    AUTO_EDIT(R.string.home_tool_auto_edit, FfIcons.AutoEdit),
    AI_VIDEO(R.string.home_tool_ai_video, FfIcons.AiVideo, arrivesInPhase = 6),
    AI_PHOTO(R.string.home_tool_ai_photo, FfIcons.AiPhoto, arrivesInPhase = 6),
    TEMPLATES(R.string.home_tool_templates, FfIcons.Templates),
    TRIM(R.string.home_tool_trim, FfIcons.Trim),
    SPEED(R.string.home_tool_speed, FfIcons.Speed),
    COMPRESS(R.string.home_tool_compress, FfIcons.Compress),
    ;

    val isAvailable: Boolean get() = arrivesInPhase == null

    /** The AI tools point to AI Studio, which shows what each AI feature needs. */
    val isAi: Boolean get() = this == AI_VIDEO || this == AI_PHOTO
}

/**
 * The Home tools that start in the gallery: Trim and Speed open one video in the editor, ready
 * for that tool; Compress opens one in Compress; Auto Edit takes up to 50 videos and photos.
 */
enum class HomeQuickTool { TRIM, SPEED, COMPRESS, AUTO_EDIT }

/** The narrowest a tool button gets, so its label fits. */
private val MIN_TOOL_WIDTH = 80.dp

/**
 * Plain icon-and-label buttons in one row. When they do not all fit, the row scrolls sideways
 * and the buttons are sized so the last one in view is cut in half, showing there is more.
 */
@Composable
internal fun HomeToolsRow(onTool: (HomeTool) -> Unit, modifier: Modifier = Modifier) {
    val edge = FrameflowTheme.spacing.screen - FrameflowTheme.spacing.sm
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = maxWidth - edge
        val fullyShown = (room / MIN_TOOL_WIDTH).toInt()
        val toolWidth = if (fullyShown >= HomeTool.entries.size) MIN_TOOL_WIDTH else room / (fullyShown + 0.5f)
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(PaddingValues(horizontal = edge)),
        ) {
            HomeTool.entries.forEach { tool -> ToolButton(tool, toolWidth, onClick = { onTool(tool) }) }
        }
    }
}

@Composable
private fun ToolButton(tool: HomeTool, width: Dp, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Column(
        modifier = Modifier
            .width(width)
            .clip(FrameflowTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val dim = if (tool.isAvailable) Modifier else Modifier.alpha(FF_DIMMED_ALPHA)
        Box(Modifier.size(44.dp).then(dim), contentAlignment = Alignment.Center) {
            FfIconImage(tool.icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = colors.textPrimary)
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = stringResource(tool.label),
            modifier = dim,
            style = FrameflowTheme.typography.caption,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xs))
        // Every button keeps the tag's height, so labels line up whether or not a tool is ready.
        Box(Modifier.height(18.dp), contentAlignment = Alignment.Center) {
            if (!tool.isAvailable) FfTag(stringResource(R.string.home_tool_soon), style = FfTagStyle.Muted)
        }
    }
}
