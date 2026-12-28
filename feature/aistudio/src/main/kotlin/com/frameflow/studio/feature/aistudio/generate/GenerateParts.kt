package com.frameflow.studio.feature.aistudio.generate

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.feature.aistudio.R
import java.util.Locale
import kotlinx.coroutines.delay
import com.frameflow.studio.core.ui.R as CoreUiR

/** The file a finished job made; null while it runs, or when it ended without one. */
internal val CloudJob.result: CloudOutput.FileResult?
    get() = (state as? CloudJobState.Done)?.output as? CloudOutput.FileResult

/**
 * A running job: a spinner, how long it has run (m:ss), Cancel, and that its provider may still
 * count the request once Cancel stops the waiting.
 */
@Composable
internal fun RunningRow(job: CloudJob, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val now = rememberNowMillis()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            FfSpinner()
            Text(
                text = stringResource(R.string.generate_making, elapsedText(now - job.startedAtMillis)),
                modifier = Modifier.weight(1f),
                style = FrameflowTheme.typography.body,
                color = colors.textPrimary,
            )
            FfButton(text = stringResource(CoreUiR.string.cloud_cancel), onClick = onCancel, style = FfButtonStyle.Ghost, compact = true)
        }
        Text(
            text = stringResource(CoreUiR.string.cloud_cancel_note, job.provider.displayName),
            style = FrameflowTheme.typography.caption,
            color = colors.textTertiary,
        )
    }
}

/** [millis] as m:ss; never below 0:00. */
internal fun elapsedText(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / MILLIS_PER_SECOND
    return String.format(Locale.ROOT, "%d:%02d", seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
}

/**
 * The time now, moved on each second while shown. It waits for a frame as an endless animation
 * does, so a test, which stops those, is not kept busy by it.
 */
@Composable
private fun rememberNowMillis(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(MILLIS_PER_SECOND)
            withInfiniteAnimationFrameMillis { }
        }
    }
    return now
}

/**
 * A field for words sent to a provider, at most [max] characters, with [label] shown while it is
 * empty and, when [counted], how many characters it holds of the [max].
 */
@Composable
internal fun PromptField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    minLines: Int = 3,
    maxLines: Int = 6,
    max: Int = CloudRules.PROMPT_MAX_LENGTH,
    counted: Boolean = true,
) {
    val colors = FrameflowTheme.colors
    Column(modifier.fillMaxWidth()) {
        BasicTextField(
            value = value,
            onValueChange = { onValueChange(it.take(max)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = label }
                .background(colors.surface1, FrameflowTheme.shapes.medium)
                .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                .padding(12.dp),
            textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            minLines = minLines,
            maxLines = maxLines,
            decorationBox = { field ->
                Box {
                    if (value.isEmpty()) Text(label, style = FrameflowTheme.typography.body, color = colors.textTertiary)
                    field()
                }
            },
        )
        if (counted) {
            Text(
                text = stringResource(R.string.generate_counter, value.length, max),
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = FrameflowTheme.spacing.xs),
                style = FrameflowTheme.typography.caption,
                color = colors.textTertiary,
            )
        }
    }
}

/** A setting chosen from a list: its [title], the [value] chosen, and a tap to choose again unless not [enabled]. */
@Composable
internal fun ChoiceRow(title: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = FrameflowTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(FrameflowTheme.shapes.medium)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.md),
    ) {
        Text(title, modifier = Modifier.weight(1f), style = FrameflowTheme.typography.body, color = if (enabled) colors.textPrimary else colors.textTertiary)
        Text(value, style = FrameflowTheme.typography.body, color = if (enabled) colors.textSecondary else colors.textTertiary)
        FfIconImage(FfIcons.ExpandMore, contentDescription = null, modifier = Modifier.size(20.dp), tint = if (enabled) colors.textSecondary else colors.textTertiary)
    }
}

/** One of [options], by [label]; picking one closes the dialog, Cancel changes nothing. */
@Composable
internal fun <T> GenerateChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FrameflowTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = { Text(title, style = FrameflowTheme.typography.heading, color = colors.textPrimary) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = colors.textPrimary, unselectedColor = colors.textTertiary),
                        )
                        Text(
                            text = label(option),
                            modifier = Modifier.padding(start = 16.dp),
                            style = FrameflowTheme.typography.body,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            FfButton(text = stringResource(CoreUiR.string.cloud_cancel), onClick = onDismiss, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}

/**
 * Runs what it is given once the app may write to shared storage: Android 8 and 9 ask for it
 * first, later Androids need nothing. A refusal runs nothing and calls [onRefused].
 */
@Composable
internal fun rememberStorageAccess(onRefused: () -> Unit): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val refused by rememberUpdatedState(onRefused)
    val waiting = remember { arrayOfNulls<() -> Unit>(1) }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val then = waiting[0]
        waiting[0] = null
        when {
            !granted -> refused()
            then != null -> then()
        }
    }
    return remember(storage) {
        { then ->
            val asks = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (asks) {
                waiting[0] = then
                storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                then()
            }
        }
    }
}

private const val MILLIS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60
