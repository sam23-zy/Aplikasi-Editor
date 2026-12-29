package com.frameflow.studio.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** A sub-page of Settings: top bar with Back, then [content], clear of the navigation bar. */
@Composable
internal fun InfoPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = title, onBack = onBack)
        content()
    }
}

@Composable
internal fun Paragraph(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(horizontal = FrameflowTheme.spacing.screen),
        style = FrameflowTheme.typography.body,
        color = FrameflowTheme.colors.textSecondary,
    )
}

/** What FRAMEFLOW keeps, where, and what it never does. */
@Composable
internal fun PrivacyContent(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val sections = listOf(
        R.string.privacy_device_title to R.string.privacy_device_body,
        R.string.privacy_media_title to R.string.privacy_media_body,
        R.string.privacy_tracking_title to R.string.privacy_tracking_body,
        R.string.privacy_backup_title to R.string.privacy_backup_body,
        R.string.privacy_ai_title to R.string.privacy_ai_body,
        R.string.privacy_cloud_title to R.string.privacy_cloud_body,
        R.string.privacy_reports_title to R.string.privacy_reports_body,
    )
    InfoPage(stringResource(R.string.privacy_title), onBack, modifier) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = FrameflowTheme.spacing.xxl)) {
            sections.forEach { (title, body) ->
                FfSectionHeader(stringResource(title))
                Paragraph(stringResource(body))
            }
        }
    }
}
