package com.frameflow.studio.core.ui.report

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.ui.R

/**
 * "Report this result": one reason, which must be picked before Open report; details, up to 500
 * characters; "Include my prompt", off, only where [subject] has one; what is sent; that reports
 * are public when they go to GitHub; and Open report, which opens the report page filled in, in a
 * Custom Tab or any browser, then closes the sheet. A phone with no browser is told so here.
 */
@Composable
fun ReportSheet(subject: ReportSubject, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val template = remember { ReportLinks.current }
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var includePrompt by rememberSaveable { mutableStateOf(false) }
    var noBrowser by rememberSaveable { mutableStateOf(false) }
    val details = rememberTextFieldState()
    val withPrompt = includePrompt && subject.prompt != null
    FfBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.report_title)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screen),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            ReasonChoices(reason, onChoose = { reason = it })
            DetailsField(details)
            if (subject.prompt != null) PromptChoice(includePrompt, onChange = { includePrompt = it })
            Text(
                text = stringResource(if (withPrompt) R.string.report_sent_prompt else R.string.report_sent),
                style = FrameflowTheme.typography.caption,
                color = colors.textSecondary,
            )
            if (ReportLinks.isPublic(template)) {
                Text(stringResource(R.string.report_public), style = FrameflowTheme.typography.caption, color = colors.textSecondary)
            }
            if (noBrowser) {
                Text(
                    text = stringResource(R.string.report_no_browser),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = FrameflowTheme.typography.body,
                    color = colors.danger,
                )
            }
            FfButton(
                text = stringResource(R.string.report_open),
                onClick = {
                    val chosen = reason ?: return@FfButton
                    val report = AiReport(
                        subject = subject,
                        reason = chosen,
                        details = details.text.toString().trim(),
                        includePrompt = withPrompt,
                        appVersion = appVersion(context),
                        dayUtc = AiReport.utcDay(System.currentTimeMillis()),
                    )
                    if (openPage(context, ReportLinks.fill(template, report.values()))) onDismiss() else noBrowser = true
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = reason != null,
            )
        }
    }
}

/** "Report", which opens [ReportSheet] for [subject]; placed beside a result's other actions. */
@Composable
fun ReportButton(subject: ReportSubject, modifier: Modifier = Modifier) {
    var reporting by rememberSaveable { mutableStateOf(false) }
    FfButton(
        text = stringResource(R.string.report_action),
        onClick = { reporting = true },
        modifier = modifier,
        style = FfButtonStyle.Ghost,
        compact = true,
    )
    if (reporting) ReportSheet(subject, onDismiss = { reporting = false })
}

/** The five reasons, one of which is picked. */
@Composable
private fun ReasonChoices(selected: ReportReason?, onChoose: (ReportReason) -> Unit) {
    val colors = FrameflowTheme.colors
    Column(Modifier.selectableGroup()) {
        ReportReason.entries.forEach { reason ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = reason == selected, role = Role.RadioButton, onClick = { onChoose(reason) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = reason == selected,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(selectedColor = colors.textPrimary, unselectedColor = colors.textTertiary),
                )
                Text(
                    text = stringResource(reason.label),
                    modifier = Modifier.padding(start = 16.dp),
                    style = FrameflowTheme.typography.body,
                    color = colors.textPrimary,
                )
            }
        }
    }
}

/** What the person adds in their own words, up to [AiReport.MAX_DETAILS] characters, with how many are used. */
@Composable
private fun DetailsField(state: TextFieldState) {
    val colors = FrameflowTheme.colors
    val label = stringResource(R.string.report_details)
    Column {
        BasicTextField(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("report_details")
                .semantics { contentDescription = label }
                .background(colors.surface2, FrameflowTheme.shapes.medium)
                .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                .padding(12.dp),
            inputTransformation = InputTransformation.maxLengthReject(AiReport.MAX_DETAILS),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
            textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorator = TextFieldDecorator { field ->
                Box {
                    if (state.text.isEmpty()) Text(label, style = FrameflowTheme.typography.body, color = colors.textTertiary)
                    field()
                }
            },
        )
        Text(
            text = stringResource(R.string.voice_text_count, state.text.length, AiReport.MAX_DETAILS),
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = FrameflowTheme.spacing.xs),
            style = FrameflowTheme.typography.caption,
            color = colors.textTertiary,
        )
    }
}

/** "Include my prompt", ticked or not. */
@Composable
private fun PromptChoice(checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = FrameflowTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(checkedColor = colors.textPrimary, uncheckedColor = colors.textTertiary, checkmarkColor = colors.canvas),
        )
        Text(
            text = stringResource(R.string.report_include_prompt),
            modifier = Modifier.padding(start = 16.dp),
            style = FrameflowTheme.typography.body,
            color = colors.textPrimary,
        )
    }
}

/** This app's version name, or empty when Android does not say. */
private fun appVersion(context: Context): String = try {
    val manager = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        manager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        manager.getPackageInfo(context.packageName, 0)
    }
    info.versionName.orEmpty()
} catch (_: PackageManager.NameNotFoundException) {
    ""
}

/** Opens [url] in a Custom Tab, or in any browser where there is none; false when nothing on the phone can open it. */
private fun openPage(context: Context, url: String): Boolean = try {
    CustomTabsIntent.Builder()
        .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
        .setShowTitle(true)
        .build()
        .launchUrl(context, url.toUri())
    true
} catch (_: ActivityNotFoundException) {
    false
}
