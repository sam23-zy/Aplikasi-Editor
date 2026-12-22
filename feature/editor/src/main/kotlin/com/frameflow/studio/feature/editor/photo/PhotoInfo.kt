package com.frameflow.studio.feature.editor.photo

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel

/** The photo's file, size and date, in the tools' place. */
@Composable
internal fun PhotoInfo(photo: PhotoUi, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    ToolPanel(title = stringResource(R.string.editor_tool_info), onDone = onDone, modifier = modifier) {
        DetailRow(stringResource(R.string.editor_photo_file), photo.displayName)
        if (photo.width > 0 && photo.height > 0) {
            DetailRow(
                stringResource(R.string.editor_photo_dimensions),
                stringResource(R.string.editor_photo_dimensions_value, photo.width, photo.height),
            )
        }
        if (photo.sizeBytes > 0) {
            DetailRow(stringResource(R.string.editor_photo_size), Formatter.formatShortFileSize(context, photo.sizeBytes))
        }
        photo.dateTakenMillis?.let { taken ->
            DetailRow(
                stringResource(R.string.editor_photo_taken),
                DateUtils.formatDateTime(context, taken, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR),
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.width(96.dp),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textTertiary,
        )
        Text(
            text = value,
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
    }
}
