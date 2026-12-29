package com.frameflow.studio.feature.settings

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** Name, version and build of this app, and the way to its licences. */
@Composable
internal fun AboutContent(appInfo: AppInfo, onBack: () -> Unit, onOpenLicences: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    InfoPage(stringResource(R.string.about_title), onBack, modifier) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = spacing.xxl)) {
            Column(Modifier.padding(horizontal = spacing.screen, vertical = spacing.xl)) {
                Text(
                    text = stringResource(R.string.about_app_name),
                    style = FrameflowTheme.typography.title,
                    color = FrameflowTheme.colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.about_tagline),
                    style = FrameflowTheme.typography.body,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
            FfListRow(
                title = stringResource(R.string.about_version),
                subtitle = appInfo.versionName,
                modifier = Modifier.semantics(mergeDescendants = true) {},
            )
            FfListRow(
                title = stringResource(R.string.about_build),
                subtitle = stringResource(R.string.about_build_value, appInfo.versionCode, appInfo.buildType, appInfo.commit),
                modifier = Modifier.semantics(mergeDescendants = true) {},
            )
            FfListRow(
                title = stringResource(R.string.about_licences),
                subtitle = stringResource(R.string.about_licences_summary),
                trailing = {
                    FfIconImage(FfIcons.ChevronRight, null, Modifier.size(20.dp), tint = FrameflowTheme.colors.textTertiary)
                },
                onClick = onOpenLicences,
            )
        }
    }
}

private enum class Licence(@StringRes val title: Int, @StringRes val components: Int, @RawRes val text: Int) {
    APACHE(R.string.licence_apache_name, R.string.licence_apache_components, R.raw.licence_apache_2_0),
    MIT(R.string.licence_mit_name, R.string.licence_mit_components, R.raw.licence_mit_checker_framework),
    BSD(R.string.licence_bsd_name, R.string.licence_bsd_components, R.raw.licence_bsd_protobuf),
    OFL(R.string.licence_ofl_name, R.string.licence_ofl_components, R.raw.licence_ofl),
}

/** Every licence the app's components come under, with its full text on request. */
@Composable
internal fun LicencesContent(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    var shown by rememberSaveable { mutableStateOf<Licence?>(null) }
    InfoPage(stringResource(R.string.licences_title), onBack, modifier) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + spacing.xxl),
        ) {
            item(key = "intro") { Paragraph(stringResource(R.string.licences_intro), Modifier.padding(top = spacing.sm)) }
            Licence.entries.forEach { licence ->
                item(key = licence.name) {
                    val name = stringResource(licence.title)
                    FfSectionHeader(name)
                    Paragraph(stringResource(licence.components))
                    FfListRow(
                        title = stringResource(if (shown == licence) R.string.licence_hide else R.string.licence_show, name),
                        onClick = { shown = if (shown == licence) null else licence },
                    )
                }
                if (shown == licence) {
                    item(key = "${licence.name}_text") { LicenceText(licence.text) }
                }
            }
        }
    }
}

@Composable
private fun LicenceText(@RawRes text: Int) {
    val resources = LocalResources.current
    val body = remember(text) { reflow(resources.openRawResource(text).bufferedReader().use { it.readText() }) }
    Text(
        text = body,
        modifier = Modifier.padding(horizontal = FrameflowTheme.spacing.screen),
        style = FrameflowTheme.typography.bodySmall,
        color = FrameflowTheme.colors.textSecondary,
    )
}

/**
 * Joins the wrapped lines of a licence file into paragraphs: the files are wrapped at about 70
 * columns, which breaks into ragged lines on a phone. A line keeps its own line when it is short (a
 * heading or title: under half the longest line) or starts a list item, and rule lines of dashes
 * become paragraph breaks. The words never change.
 */
internal fun reflow(text: String): String = buildString {
    // Blank lines and rule lines both become "", a paragraph break.
    val lines = text.lines().map { line -> line.trim().takeIf { it.any(Char::isLetterOrDigit) }.orEmpty() }
    val width = lines.maxOf(String::length)
    var previous: String? = null
    var paragraphBreak = false
    for (line in lines) {
        if (line.isEmpty()) {
            paragraphBreak = true
            continue
        }
        if (previous != null) {
            append(
                when {
                    paragraphBreak -> "\n\n"
                    line.startsWithListMarker() || previous.length * 2 < width -> "\n"
                    else -> " "
                },
            )
        }
        append(line)
        previous = line
        paragraphBreak = false
    }
}

private fun String.startsWithListMarker(): Boolean = length > 1 && this[0] in "*-•" && this[1] == ' '
