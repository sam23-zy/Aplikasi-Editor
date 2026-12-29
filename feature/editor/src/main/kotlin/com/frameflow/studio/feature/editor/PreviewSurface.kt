package com.frameflow.studio.feature.editor

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.TestTags

/**
 * The project's picture in its aspect ratio; tapping it plays or pauses. Under it are the time
 * (tap to go to a time), frame steps and play/pause. In [fullScreen] the same picture fills a
 * black screen with [FullScreenControls] under it: the player keeps its one surface throughout,
 * so nothing has to be handed from one view to another. [stageOverlay] draws over the picture,
 * as a child of it, so the taps it leaves still play and pause; it is told whether it may be
 * worked with, which it may not in full screen. [transportExtra] goes by the time, before the
 * frame steps (the keyframe button).
 */
@Composable
internal fun PreviewSurface(
    player: Player?,
    aspect: AspectRatio,
    frameRate: Int,
    playheadUs: Long,
    durationUs: Long,
    preview: PreviewState,
    canPlay: Boolean,
    fullScreen: Boolean,
    onTogglePlay: () -> Unit,
    onStepFrame: (Int) -> Unit,
    onGoToTime: () -> Unit,
    onFullScreen: (Boolean) -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
    stageOverlay: @Composable BoxScope.(interactive: Boolean) -> Unit = {},
    transportExtra: @Composable RowScope.() -> Unit = {},
) {
    val spacing = FrameflowTheme.spacing
    KeepScreenOnWhile(preview.isPlaying)
    Column(if (fullScreen) modifier.background(Color.Black) else modifier) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (fullScreen) {
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                    } else {
                        Modifier.padding(horizontal = spacing.screen, vertical = spacing.md)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            val width = min(maxWidth, maxHeight * aspect.value)
            Box(
                modifier = Modifier
                    .size(width, width / aspect.value)
                    .clip(if (fullScreen) RectangleShape else FrameflowTheme.shapes.small)
                    .background(Color.Black)
                    .testTag("preview_stage")
                    .clickable(
                        enabled = canPlay,
                        onClickLabel = stringResource(if (preview.isPlaying) R.string.editor_pause else R.string.editor_play),
                        role = Role.Button,
                        onClick = onTogglePlay,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (player != null && canPlay) PlayerFrame(player)
                if (canPlay) stageOverlay(!fullScreen)
                when {
                    !canPlay -> StageMessage(
                        title = stringResource(R.string.editor_media_offline),
                        message = stringResource(R.string.editor_media_offline_message),
                    )
                    // Some phones cannot decode and stack several layers at once; the export renders them apart.
                    preview.failed && preview.layered -> StageMessage(title = stringResource(R.string.editor_cannot_play_layers), message = null)
                    preview.failed -> StageMessage(title = stringResource(R.string.editor_cannot_play), message = null)
                }
                if (!fullScreen && canPlay) {
                    FullScreenButton(
                        onClick = { onFullScreen(true) },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(spacing.xs),
                    )
                }
            }
        }
        if (fullScreen) {
            FullScreenControls(
                frameRate = frameRate,
                playheadUs = playheadUs,
                durationUs = durationUs,
                isPlaying = preview.isPlaying,
                canPlay = canPlay,
                onTogglePlay = onTogglePlay,
                onScrub = onScrub,
                onScrubEnd = onScrubEnd,
                onExit = { onFullScreen(false) },
            )
        } else {
            Transport(
                frameRate = frameRate,
                playheadUs = playheadUs,
                durationUs = durationUs,
                isPlaying = preview.isPlaying,
                canPlay = canPlay,
                onTogglePlay = onTogglePlay,
                onStepFrame = onStepFrame,
                onGoToTime = onGoToTime,
                extra = transportExtra,
            )
        }
    }
}

/** "00:03:12 / 00:15:00": where the playhead is, and how long the project is. */
internal fun timeOf(positionUs: Long, durationUs: Long, frameRate: Int, current: Color, total: Color): AnnotatedString =
    buildAnnotatedString {
        withStyle(SpanStyle(color = current)) { append(TimeFormat.timecode(positionUs, frameRate)) }
        withStyle(SpanStyle(color = total)) {
            append(" / ")
            append(TimeFormat.timecode(durationUs, frameRate))
        }
    }

@OptIn(UnstableApi::class)
@Composable
private fun PlayerFrame(player: Player) {
    // A SurfaceView: the composition player renders to SurfaceView or SurfaceHolder outputs only.
    // No shutter: media3's is lifted only by a first-frame event it hears, and over a composition
    // it stayed down, leaving the stage black. The surface is black by itself until the first frame
    // is drawn, and then keeps showing it, paused or playing, until the next one.
    ContentFrame(player = player, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit, shutter = {})
}

/** Playback keeps the screen awake; pausing lets it sleep again. */
@Composable
private fun KeepScreenOnWhile(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun FullScreenButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.editor_full_screen)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(FfIcons.FullScreen, contentDescription = null, modifier = Modifier.size(22.dp), tint = Color.White)
    }
}

@Composable
private fun StageMessage(title: String, message: String?) {
    val colors = FrameflowTheme.colors
    Column(
        modifier = Modifier.padding(FrameflowTheme.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
    ) {
        FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(24.dp), tint = colors.textSecondary)
        Text(title, style = FrameflowTheme.typography.bodyStrong, color = Color.White, textAlign = TextAlign.Center)
        if (message != null) {
            Text(message, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Transport(
    frameRate: Int,
    playheadUs: Long,
    durationUs: Long,
    isPlaying: Boolean,
    canPlay: Boolean,
    onTogglePlay: () -> Unit,
    onStepFrame: (Int) -> Unit,
    onGoToTime: () -> Unit,
    extra: @Composable RowScope.() -> Unit,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val hasLength = durationUs > 0
    Row(
        modifier = Modifier.padding(start = spacing.screen - spacing.xs, end = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = timeOf(playheadUs, durationUs, frameRate, current = colors.textPrimary, total = colors.textTertiary),
            modifier = Modifier
                .weight(1f)
                .testTag(TestTags.EDITOR_TIME)
                .clip(FrameflowTheme.shapes.small)
                .clickable(onClickLabel = stringResource(R.string.editor_go_to_time), role = Role.Button, onClick = onGoToTime)
                .padding(horizontal = spacing.xs, vertical = spacing.md),
            style = FrameflowTheme.typography.timecode,
            maxLines = 1,
            // Where the playhead is stays in view when the row is short of room; the length gives way.
            overflow = TextOverflow.Ellipsis,
        )
        extra()
        FfIconButton(
            icon = FfIcons.FramePrevious,
            contentDescription = stringResource(R.string.editor_previous_frame),
            onClick = { onStepFrame(-1) },
            enabled = hasLength,
            tint = colors.textPrimary,
        )
        FfIconButton(
            icon = if (isPlaying) FfIcons.Pause else FfIcons.Play,
            contentDescription = stringResource(if (isPlaying) R.string.editor_pause else R.string.editor_play),
            onClick = onTogglePlay,
            modifier = Modifier.testTag(TestTags.EDITOR_PLAY),
            enabled = canPlay,
            tint = colors.textPrimary,
            iconSize = 28.dp,
        )
        FfIconButton(
            icon = FfIcons.FrameNext,
            contentDescription = stringResource(R.string.editor_next_frame),
            onClick = { onStepFrame(1) },
            enabled = hasLength,
            tint = colors.textPrimary,
        )
    }
}
