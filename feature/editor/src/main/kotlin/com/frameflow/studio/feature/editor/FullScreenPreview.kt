package com.frameflow.studio.feature.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * What full screen shows under the picture: a scrubber, play/pause, the time and the way out.
 * The system bars are hidden while it is shown, and Back leaves full screen.
 */
@Composable
internal fun FullScreenControls(
    frameRate: Int,
    playheadUs: Long,
    durationUs: Long,
    isPlaying: Boolean,
    canPlay: Boolean,
    onTogglePlay: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HideSystemBars()
    BackHandler(onBack = onExit)
    // While the person drags, show where they are, not where the player has caught up to.
    var scrubUs by remember { mutableStateOf<Long?>(null) }
    val length = durationUs.coerceAtLeast(0)
    val positionUs = (scrubUs ?: playheadUs).coerceIn(0, length)
    Column(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = FrameflowTheme.spacing.md),
    ) {
        Scrubber(
            positionUs = positionUs,
            durationUs = length,
            enabled = canPlay && length > 0,
            onScrub = { target ->
                scrubUs = target
                onScrub(target)
            },
            onScrubEnd = {
                scrubUs = null
                onScrubEnd()
            },
            contentDescription = stringResource(R.string.editor_playhead),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            FfIconButton(
                icon = if (isPlaying) FfIcons.Pause else FfIcons.Play,
                contentDescription = stringResource(if (isPlaying) R.string.editor_pause else R.string.editor_play),
                onClick = onTogglePlay,
                enabled = canPlay,
                tint = Color.White,
                iconSize = 28.dp,
            )
            Spacer(Modifier.width(FrameflowTheme.spacing.xs))
            Text(
                text = timeOf(positionUs, length, frameRate, current = Color.White, total = FrameflowTheme.colors.textSecondary),
                style = FrameflowTheme.typography.timecode,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            FfIconButton(
                icon = FfIcons.FullScreenExit,
                contentDescription = stringResource(R.string.editor_exit_full_screen),
                onClick = onExit,
                tint = Color.White,
            )
        }
    }
}

/** Hides the status and navigation bars until it leaves the composition; a swipe shows them for a moment. */
@Composable
private fun HideSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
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
    val track = Color.White.copy(alpha = 0.24f)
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
