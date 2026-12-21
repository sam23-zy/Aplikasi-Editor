package com.frameflow.studio.feature.editor

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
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

/** The project's preview in its aspect ratio, with play/pause, timecode and a scrubber. */
@Composable
internal fun PreviewSurface(
    player: Player?,
    aspect: AspectRatio,
    frameRate: Int,
    preview: PreviewState,
    canPlay: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    Column(modifier) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = spacing.screen, vertical = spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            val width = min(maxWidth, maxHeight * aspect.value)
            Box(
                modifier = Modifier
                    .size(width, width / aspect.value)
                    .clip(FrameflowTheme.shapes.small)
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (player != null && canPlay) PlayerFrame(player)
                when {
                    !canPlay -> StageMessage(
                        title = stringResource(R.string.editor_media_offline),
                        message = stringResource(R.string.editor_media_offline_message),
                    )
                    preview.failed -> StageMessage(title = stringResource(R.string.editor_cannot_play), message = null)
                }
            }
        }
        Transport(
            frameRate = frameRate,
            preview = preview,
            canPlay = canPlay,
            onTogglePlay = onTogglePlay,
            onSeek = onSeek,
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerFrame(player: Player) {
    // A SurfaceView: the composition player renders to SurfaceView or SurfaceHolder outputs only.
    ContentFrame(player = player, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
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
    preview: PreviewState,
    canPlay: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    // While the user scrubs, show where they are, not where the player has caught up to.
    var scrubUs by remember { mutableStateOf<Long?>(null) }
    val durationUs = preview.durationUs.coerceAtLeast(0)
    val positionUs = (scrubUs ?: preview.positionUs).coerceIn(0, durationUs)

    Column(Modifier.padding(horizontal = spacing.screen)) {
        Scrubber(
            positionUs = positionUs,
            durationUs = durationUs,
            enabled = canPlay && durationUs > 0,
            onScrub = { target ->
                scrubUs = target
                onSeek(target)
            },
            onScrubEnd = { scrubUs = null },
            contentDescription = stringResource(R.string.editor_playhead),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = TimeFormat.timecode(positionUs, frameRate),
                style = FrameflowTheme.typography.timecode,
                color = colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            FfIconButton(
                icon = if (preview.isPlaying) FfIcons.Pause else FfIcons.Play,
                contentDescription = stringResource(if (preview.isPlaying) R.string.editor_pause else R.string.editor_play),
                onClick = onTogglePlay,
                enabled = canPlay,
                tint = colors.textPrimary,
                iconSize = 28.dp,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = TimeFormat.timecode(durationUs, frameRate),
                style = FrameflowTheme.typography.timecode,
                color = colors.textTertiary,
            )
        }
    }
}

/** A thin playhead track: tap or drag to move through the project. */
@Composable
private fun Scrubber(
    positionUs: Long,
    durationUs: Long,
    enabled: Boolean,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    contentDescription: String,
) {
    val colors = FrameflowTheme.colors
    val active = if (enabled) colors.accent else colors.textTertiary
    val track = colors.surface3
    val fraction = if (durationUs > 0) (positionUs.toFloat() / durationUs).coerceIn(0f, 1f) else 0f
    val canScrub by rememberUpdatedState(enabled)
    val length by rememberUpdatedState(durationUs)
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onScrubEnd)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(positionUs.toFloat(), 0f..durationUs.coerceAtLeast(1).toFloat())
                if (enabled) {
                    setProgress { target ->
                        scrub(target.toLong().coerceIn(0, length))
                        end()
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(Unit) {
                val inset = THUMB_RADIUS.toPx()
                fun positionAt(x: Float): Long {
                    val usable = (size.width - 2 * inset).coerceAtLeast(1f)
                    return (((x - inset) / usable).coerceIn(0f, 1f) * length).toLong()
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!canScrub || length <= 0) return@awaitEachGesture
                    scrub(positionAt(down.position.x))
                    drag(down.id) { change ->
                        scrub(positionAt(change.position.x))
                        change.consume()
                    }
                    end()
                }
            },
    ) {
        val inset = THUMB_RADIUS.toPx()
        val y = size.height / 2
        val x = inset + (size.width - 2 * inset) * fraction
        val stroke = 3.dp.toPx()
        drawLine(track, Offset(inset, y), Offset(size.width - inset, y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(active, Offset(inset, y), Offset(x, y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(active, radius = inset, center = Offset(x, y))
    }
}

private val THUMB_RADIUS = 6.dp
