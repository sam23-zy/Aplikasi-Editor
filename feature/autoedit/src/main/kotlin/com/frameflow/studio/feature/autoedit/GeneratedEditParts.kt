package com.frameflow.studio.feature.autoedit

import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

// The parts Auto Edit and the template screens share.

/**
 * "Looking through 3 of 8", a bar, a note that nothing leaves the phone, and Cancel. AI Auto Edit
 * says the same with its own [title] and [note].
 */
@Composable
internal fun LookingProgress(
    done: Int,
    total: Int,
    onCancel: () -> Unit,
    title: String = stringResource(R.string.auto_edit_looking, done, total),
    note: String = stringResource(R.string.auto_edit_looking_note),
) {
    val colors = FrameflowTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = FrameflowTheme.spacing.screen),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = FrameflowTheme.typography.bodyStrong,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.md))
        FfLinearProgress(
            progress = if (total > 0) done.toFloat() / total else 0f,
            modifier = Modifier.testTag("auto_edit_progress"),
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.md))
        Text(
            text = note,
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.xl))
        FfButton(
            text = stringResource(R.string.auto_edit_cancel),
            onClick = onCancel,
            style = FfButtonStyle.Outline,
            modifier = Modifier.testTag("auto_edit_cancel"),
        )
    }
}

/** Edit and Export, held until the edit is [ready] and while it is [saving]. */
@Composable
internal fun SaveButtons(saving: Boolean, onEdit: () -> Unit, onExport: () -> Unit, ready: Boolean = true) {
    val enabled = ready && !saving
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.md),
    ) {
        FfButton(
            text = stringResource(R.string.auto_edit_edit),
            onClick = onEdit,
            modifier = Modifier.weight(1f).testTag("auto_edit_edit"),
            style = FfButtonStyle.Secondary,
            enabled = enabled,
        )
        FfButton(
            text = stringResource(R.string.auto_edit_export),
            onClick = onExport,
            modifier = Modifier.weight(1f).testTag("auto_edit_export"),
            enabled = enabled,
        )
    }
}

/** Playback keeps the screen awake; pausing lets it sleep again. */
@Composable
internal fun KeepScreenOnWhile(active: Boolean, view: View) {
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
}

/** A row naming an option, with its [value] (cut short when long) and an arrow to its sheet. */
@Composable
internal fun OptionRow(title: String, value: String, tag: String, note: String? = null, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    FfListRow(
        title = title,
        subtitle = note,
        modifier = Modifier.testTag(tag),
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    modifier = Modifier.widthIn(max = 180.dp),
                    style = FrameflowTheme.typography.body,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FfIconImage(FfIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textTertiary)
            }
        },
        onClick = onClick,
    )
}

/** Keeps the first [limit] characters of what is typed or pasted, never splitting a character in two. */
internal class KeepFirst(private val limit: Int) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (length <= limit) return
        var end = limit
        if (Character.isHighSurrogate(charAt(end - 1))) end--
        replace(end, length, "")
    }
}

@Composable
internal fun ChoiceSheet(title: String, tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    FfBottomSheet(onDismiss = onDismiss, title = title) {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag(tag), content = content)
    }
}

/** One choice; the chosen one carries a check. */
@Composable
internal fun Choice(text: String, selected: Boolean, detail: String? = null, onClick: () -> Unit) {
    FfListRow(
        title = text,
        subtitle = detail,
        modifier = Modifier.semantics { this.selected = selected },
        trailing = if (selected) {
            { FfIconImage(FfIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.accentText) }
        } else {
            null
        },
        onClick = onClick,
    )
}
