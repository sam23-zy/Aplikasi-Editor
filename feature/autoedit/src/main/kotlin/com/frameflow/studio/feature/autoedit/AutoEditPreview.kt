package com.frameflow.studio.feature.autoedit

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.TimeFormat

/**
 * A made edit playing in its own [frame], as large as [modifier] allows. Tapping it plays or
 * pauses. While it [waiting] (its music made or its beat found), a spinner says it is on its way.
 */
@Composable
internal fun EditPreview(
    frame: AspectRatio,
    player: Player?,
    isPlaying: Boolean,
    waiting: Boolean,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.auto_edit_preview)
    val playing = stringResource(if (isPlaying) R.string.auto_edit_playing else R.string.auto_edit_paused)
    val action = stringResource(if (isPlaying) R.string.auto_edit_pause else R.string.auto_edit_play)
    Box(modifier.padding(horizontal = FrameflowTheme.spacing.screen), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(frame.value)
                .clip(FrameflowTheme.shapes.medium)
                .background(Color.Black)
                .testTag("auto_edit_preview")
                .semantics {
                    contentDescription = label
                    stateDescription = playing
                }
                .clickable(onClickLabel = action, role = Role.Button, onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            if (player != null) PlayerFrame(player)
            when {
                waiting -> FfSpinner(size = 28.dp)
                !isPlaying -> FfIconImage(FfIcons.Play, contentDescription = null, modifier = Modifier.size(44.dp), tint = Color.White)
            }
        }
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

/** Where the preview is, and a bar to move it: "0:12 ───●─── 0:28". */
@Composable
internal fun PlaybackBar(positionUs: Long, durationUs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val lengthUs = durationUs.coerceAtLeast(1)
    Row(
        modifier.fillMaxWidth().padding(horizontal = FrameflowTheme.spacing.screen),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
    ) {
        Text(TimeFormat.duration(positionUs.coerceIn(0, lengthUs)), style = FrameflowTheme.typography.timecode, color = colors.textSecondary)
        FfSlider(
            value = positionUs.coerceIn(0, lengthUs).toFloat(),
            onValueChange = { onSeek(it.toLong()) },
            contentDescription = stringResource(R.string.auto_edit_position),
            modifier = Modifier.weight(1f).testTag("auto_edit_seek"),
            valueRange = 0f..lengthUs.toFloat(),
        )
        Text(TimeFormat.duration(durationUs), style = FrameflowTheme.typography.timecode, color = colors.textSecondary)
    }
}
