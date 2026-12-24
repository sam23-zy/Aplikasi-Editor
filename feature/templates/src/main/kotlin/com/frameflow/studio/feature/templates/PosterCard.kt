package com.frameflow.studio.feature.templates

import android.graphics.Typeface
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

private const val POSTER_ASPECT = 3f / 4f

/** Above this luminance, the middle of a poster's gradient takes dark ink rather than light. */
private const val LIGHT_GROUND = 0.179f

/**
 * A drawn poster: the template's colours as a vertical gradient with its name in its own font, and,
 * under the poster, its length and number of clips. A saved template's picture goes under its name.
 * [onMenu] is the long press; null gives none.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PosterCard(
    poster: TemplatePoster,
    face: Typeface?,
    onOpen: () -> Unit,
    onMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val top = Color(poster.top)
    val bottom = Color(poster.bottom)
    val ink = if (lerp(top, bottom, 0.5f).luminance() > LIGHT_GROUND) colors.canvas else colors.textPrimary
    val family = remember(face) { face?.let { FontFamily(it) } }
    Column(
        modifier
            .testTag("template_poster_${poster.id}")
            .clip(FrameflowTheme.shapes.small)
            .combinedClickable(
                onLongClickLabel = onMenu?.let { stringResource(R.string.templates_cd_options, poster.name) },
                onLongClick = onMenu,
                onClick = onOpen,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(POSTER_ASPECT)
                .clip(FrameflowTheme.shapes.small)
                .background(Brush.verticalGradient(listOf(top, bottom))),
        ) {
            Column(
                Modifier.matchParentSize().padding(spacing.md),
                verticalArrangement = if (poster.image == null) Arrangement.Center else Arrangement.Top,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = poster.name,
                    style = FrameflowTheme.typography.heading,
                    fontFamily = family,
                    color = ink,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (poster.image != null) {
                    Spacer(Modifier.height(spacing.sm))
                    AsyncImage(
                        model = poster.image,
                        contentDescription = null,
                        modifier = Modifier
                            .testTag("template_poster_image_${poster.id}")
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(FrameflowTheme.shapes.small),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
        Text(
            text = posterDetail(poster),
            modifier = Modifier.padding(top = spacing.xs),
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
        )
    }
}

/** "15 s · 8 clips": the poster's length to the nearest second, at least one, and its clips. */
@Composable
internal fun posterDetail(poster: TemplatePoster): String {
    val seconds = ((poster.lengthUs + 500_000) / 1_000_000).coerceAtLeast(1).toInt()
    return stringResource(
        R.string.templates_poster_detail,
        stringResource(R.string.templates_seconds, seconds),
        pluralStringResource(R.plurals.templates_clips, poster.slots, poster.slots),
    )
}
