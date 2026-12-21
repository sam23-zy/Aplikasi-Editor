package com.frameflow.studio.feature.gallery

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.MediaKind

/** Full-screen look at one item (videos play), with the same pick toggle as the grid. */
@Composable
internal fun MediaPreview(
    item: DeviceMedia,
    order: Int?,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            when (item.kind) {
                MediaKind.VIDEO -> VideoPreview(item.uri, Modifier.fillMaxSize())
                else -> AsyncImage(
                    model = item.uri,
                    contentDescription = item.displayName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FfIconButton(FfIcons.Close, stringResource(R.string.gallery_cd_close_preview), onDismiss, tint = Color.White)
                Text(
                    text = item.displayName,
                    modifier = Modifier.weight(1f).padding(end = FrameflowTheme.spacing.lg),
                    style = FrameflowTheme.typography.body,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(FrameflowTheme.spacing.screen),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (order != null) {
                    FfButton(
                        text = stringResource(R.string.gallery_preview_selected, order),
                        onClick = onToggle,
                        style = FfButtonStyle.Secondary,
                        icon = FfIcons.Check,
                    )
                } else {
                    FfButton(text = stringResource(R.string.gallery_preview_select), onClick = onToggle)
                }
            }
        }
    }
}

/** Plays [uri] on a loop; tap to pause. The player lives only as long as the preview. */
@OptIn(UnstableApi::class)
@Composable
private fun VideoPreview(uri: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LifecycleStartEffect(player) {
        onStopOrDispose { player.pause() }
    }
    val playPause = rememberPlayPauseButtonState(player)
    val label = stringResource(R.string.gallery_cd_play_pause)
    Box(modifier.clickable(onClickLabel = label, onClick = playPause::onClick)) {
        ContentFrame(player = player, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (playPause.showPlay) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                FfIconImage(FfIcons.Play, null, Modifier.size(32.dp), tint = Color.White)
            }
        }
    }
}
