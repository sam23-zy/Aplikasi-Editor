package com.frameflow.studio.feature.editor.work

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.editor.R
import kotlin.math.roundToInt

/**
 * What the editor waits for, in front of it: a spinner while a frame is frozen, which takes a
 * moment; while a clip is reversed, its scenes or a photo's subject are found (or the cut-out model
 * is downloaded for it), how far it has come and Cancel, which
 * back also means. A tap outside does nothing, so the work is never stopped by accident.
 */
@Composable
internal fun WorkDialog(work: EditorWork, onCancel: () -> Unit) {
    Dialog(
        onDismissRequest = { if (work is EditorWork.Measured) onCancel() },
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        val colors = FrameflowTheme.colors
        val spacing = FrameflowTheme.spacing
        Column(
            modifier = Modifier
                .widthIn(min = 260.dp, max = 360.dp)
                .clip(FrameflowTheme.shapes.large)
                .background(colors.surface2)
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            when (work) {
                EditorWork.Freezing, EditorWork.MakingVoiceover -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    FfSpinner()
                    Text(
                        text = stringResource(if (work == EditorWork.Freezing) R.string.editor_freezing else R.string.editor_making_voiceover),
                        style = FrameflowTheme.typography.body,
                        color = colors.textPrimary,
                    )
                }
                is EditorWork.Measured -> {
                    val percent = (work.progress * PERCENT).roundToInt()
                    val title = when (work) {
                        is EditorWork.Reversing -> stringResource(R.string.editor_reversing, percent)
                        is EditorWork.FindingScenes -> stringResource(R.string.editor_finding_scenes, percent)
                        is EditorWork.FindingSubject -> stringResource(
                            if (work.downloading) R.string.editor_downloading_cutout_model else R.string.editor_finding_subject,
                            percent,
                        )
                        is EditorWork.FindingFaces -> stringResource(
                            if (work.downloading) R.string.editor_downloading_face_model else R.string.editor_finding_faces,
                            percent,
                        )
                        // The bar shows how far it has come; the words, which clip it is on.
                        is EditorWork.SmartCropping -> if (work.downloading) {
                            stringResource(R.string.editor_downloading_face_model, percent)
                        } else {
                            stringResource(R.string.editor_following_faces, work.part, work.of)
                        }
                        is EditorWork.Listening -> if (work.downloading) {
                            stringResource(R.string.editor_downloading_speech_model, percent)
                        } else {
                            stringResource(R.string.editor_listening, work.part, work.of)
                        }
                    }
                    Text(
                        text = title,
                        style = FrameflowTheme.typography.heading,
                        color = colors.textPrimary,
                    )
                    FfLinearProgress(work.progress)
                    FfButton(
                        text = stringResource(R.string.editor_cancel),
                        onClick = onCancel,
                        modifier = Modifier.align(Alignment.End),
                        style = FfButtonStyle.Ghost,
                        compact = true,
                    )
                }
            }
        }
    }
}

private const val PERCENT = 100
