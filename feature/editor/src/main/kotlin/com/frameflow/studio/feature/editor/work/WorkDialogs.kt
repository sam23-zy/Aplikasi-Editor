package com.frameflow.studio.feature.editor.work

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.feature.editor.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.frameflow.studio.core.ui.R as CoreUiR

/**
 * What the editor waits for, in front of it: a spinner while a frame is frozen, which takes a
 * moment; while a clip is reversed, its scenes or a photo's subject are found (or the cut-out model
 * is downloaded for it), how far it has come and Cancel, which
 * back also means. A cloud job shows how far it has come where that is measured, else the time
 * waited, ticking each second by [nowMillis]; there Back leaves the editor through [onLeave], as
 * the job goes on without it, and only Cancel stops waiting. A tap outside does nothing, so the
 * work is never stopped by accident.
 */
@Composable
internal fun WorkDialog(
    work: EditorWork,
    onCancel: () -> Unit,
    onLeave: () -> Unit = {},
    nowMillis: () -> Long = System::currentTimeMillis,
) {
    Dialog(
        onDismissRequest = {
            when (work) {
                is EditorWork.Measured -> onCancel()
                is EditorWork.Cloud -> onLeave()
                else -> Unit
            }
        },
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
                is EditorWork.Cloud -> CloudWaiting(work, onCancel, nowMillis)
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

/** A cloud job: what it does and with whom, how far it has come or how long it has waited, and Cancel with what it means. */
@Composable
private fun ColumnScope.CloudWaiting(work: EditorWork.Cloud, onCancel: () -> Unit, nowMillis: () -> Long) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val name = work.provider.displayName
    Text(
        text = stringResource(work.kind.waitingTitle, name),
        style = FrameflowTheme.typography.heading,
        color = colors.textPrimary,
    )
    val progress = work.progress
    if (progress != null) {
        Text(
            text = stringResource(R.string.editor_speech_percent, (progress * PERCENT).roundToInt()),
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        FfLinearProgress(progress)
    } else {
        val waitedMillis by produceState(nowMillis() - work.startedAtMillis, work.startedAtMillis) {
            while (true) {
                delay(TICK_MILLIS)
                value = nowMillis() - work.startedAtMillis
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            FfSpinner()
            Text(
                text = TimeFormat.duration(waitedMillis.coerceAtLeast(0) * MICROS_PER_MILLI),
                style = FrameflowTheme.typography.numeric,
                color = colors.textSecondary,
            )
        }
    }
    FfButton(
        text = stringResource(R.string.editor_cancel),
        onClick = onCancel,
        modifier = Modifier.align(Alignment.End),
        style = FfButtonStyle.Ghost,
        compact = true,
    )
    Text(
        text = stringResource(CoreUiR.string.cloud_cancel_note, name),
        style = FrameflowTheme.typography.caption,
        color = colors.textTertiary,
    )
}

/** The title of a cloud job the editor waits for. */
private val CloudJobKind.waitingTitle: Int
    get() = when (this) {
        CloudJobKind.CAPTIONS -> R.string.editor_cloud_captions
        CloudJobKind.ERASE -> R.string.editor_cloud_erasing
        CloudJobKind.UPSCALE -> R.string.editor_cloud_upscaling
        CloudJobKind.ENHANCE -> R.string.editor_cloud_enhancing
        // Made elsewhere; the editor never waits for them.
        CloudJobKind.TRANSCRIPT, CloudJobKind.IMAGE, CloudJobKind.MUSIC, CloudJobKind.VIDEO -> R.string.editor_cloud_waiting
    }

private const val PERCENT = 100
private const val TICK_MILLIS = 1_000L
private const val MICROS_PER_MILLI = 1_000L
