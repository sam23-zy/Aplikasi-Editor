package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.RetouchUi
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.text.TextSlider
import kotlin.math.roundToInt

/**
 * The photo's retouch: how many faces were found, then four strengths, each tried on the photo as
 * its slider moves and set on release: Smooth skin, Even tone, Brighten eyes and Whiten teeth. Find
 * faces again looks anew and keeps the strengths; Remove retouch puts the faces back as they were.
 */
@Composable
internal fun RetouchPanel(
    retouch: RetouchUi,
    onPreview: (smooth: Float, even: Float, eyes: Float, teeth: Float) -> Unit,
    onCommit: (smooth: Float, even: Float, eyes: Float, teeth: Float) -> Unit,
    onFindAgain: () -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    val saved = retouch.retouch
    ToolPanel(title = stringResource(R.string.editor_tool_retouch), onDone = onDone, modifier = modifier) {
        Text(
            text = pluralStringResource(R.plurals.photo_retouch_faces_found, saved.faces.size, saved.faces.size),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
        )
        TextSlider(
            key = "retouch_smooth",
            label = stringResource(R.string.photo_retouch_smooth),
            committed = saved.smooth,
            range = 0f..1f,
            valueText = { percentLabel(wholePercent(it)) },
            preview = { onPreview(it, saved.even, saved.eyes, saved.teeth) },
            commit = { onCommit(wholePercent(it), saved.even, saved.eyes, saved.teeth) },
        )
        TextSlider(
            key = "retouch_even",
            label = stringResource(R.string.photo_retouch_even),
            committed = saved.even,
            range = 0f..1f,
            valueText = { percentLabel(wholePercent(it)) },
            preview = { onPreview(saved.smooth, it, saved.eyes, saved.teeth) },
            commit = { onCommit(saved.smooth, wholePercent(it), saved.eyes, saved.teeth) },
        )
        TextSlider(
            key = "retouch_eyes",
            label = stringResource(R.string.photo_retouch_eyes),
            committed = saved.eyes,
            range = 0f..1f,
            valueText = { percentLabel(wholePercent(it)) },
            preview = { onPreview(saved.smooth, saved.even, it, saved.teeth) },
            commit = { onCommit(saved.smooth, saved.even, wholePercent(it), saved.teeth) },
        )
        TextSlider(
            key = "retouch_teeth",
            label = stringResource(R.string.photo_retouch_teeth),
            committed = saved.teeth,
            range = 0f..1f,
            valueText = { percentLabel(wholePercent(it)) },
            preview = { onPreview(saved.smooth, saved.even, saved.eyes, it) },
            commit = { onCommit(saved.smooth, saved.even, saved.eyes, wholePercent(it)) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            FfButton(
                text = stringResource(R.string.photo_retouch_find_again),
                onClick = onFindAgain,
                style = FfButtonStyle.Secondary,
                compact = true,
            )
            FfButton(
                text = stringResource(R.string.photo_retouch_remove),
                onClick = onRemove,
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
    }
}

/** [share] to the nearest whole percent. */
private fun wholePercent(share: Float): Float = (share * PERCENT).roundToInt() / PERCENT

private const val PERCENT = 100f
