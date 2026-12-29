package com.frameflow.studio.feature.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.DeviceAlbum
import com.frameflow.studio.core.ui.MediaThumbnail

private const val ALL_MEDIA_KEY = "frameflow:all-media"

/** "All media" first, then the device's albums: cover, name and count. */
@Composable
internal fun AlbumList(
    albums: List<DeviceAlbum>,
    onOpen: (DeviceAlbum) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
) {
    val colors = FrameflowTheme.colors
    LazyColumn(modifier.fillMaxSize(), state = state, contentPadding = contentPadding) {
        items(albums, key = { it.id ?: ALL_MEDIA_KEY }) { album ->
            FfListRow(
                title = album.label(),
                subtitle = pluralStringResource(R.plurals.gallery_item_count, album.count, album.count),
                leading = {
                    MediaThumbnail(
                        uri = album.coverUri,
                        kind = album.coverKind,
                        modifier = Modifier.size(52.dp).clip(FrameflowTheme.shapes.small),
                        rotationDegrees = album.coverRotationDegrees,
                    )
                },
                trailing = { FfIconImage(FfIcons.ChevronRight, null, Modifier.size(20.dp), tint = colors.textTertiary) },
                onClick = { onOpen(album) },
            )
        }
    }
}

/** The open album's name and count, with the way back to the list. */
@Composable
internal fun AlbumHeader(album: DeviceAlbum, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 4.dp, end = FrameflowTheme.spacing.screen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FfIconButton(FfIcons.Back, stringResource(R.string.gallery_cd_albums), onBack, iconSize = 20.dp)
            Spacer(Modifier.width(4.dp))
            Text(
                text = album.label(),
                modifier = Modifier.weight(1f),
                style = FrameflowTheme.typography.bodyStrong,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.gallery_item_count, album.count, album.count),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
        FfDivider()
    }
}

@Composable
internal fun DeviceAlbum.label(): String =
    name ?: stringResource(if (id == null) R.string.gallery_album_all else R.string.gallery_album_other)
