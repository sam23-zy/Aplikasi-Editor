package com.frameflow.studio.core.ui.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.ui.R

/**
 * Asked before the first request to [provider] for [use]: what goes where, whose terms apply and
 * whose credits are used. Auto Edit's consent says what it sends, apart from Gemini's other
 * consent, which now covers testing the key. Only "Allow and continue" allows; Cancel, Back and tapping outside do not.
 */
@Composable
fun ConsentDialog(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL, onAllow: () -> Unit, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    val sent = when (provider) {
        AiProviderId.GROQ -> R.string.cloud_consent_groq
        AiProviderId.STABILITY -> R.string.cloud_consent_stability
        AiProviderId.GEMINI -> if (use == CloudUse.AUTO_EDIT) R.string.cloud_consent_gemini_auto_edit else R.string.cloud_consent_gemini
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = {
            Text(
                stringResource(R.string.cloud_consent_title, provider.displayName),
                style = FrameflowTheme.typography.heading,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(sent), style = FrameflowTheme.typography.body, color = colors.textSecondary)
                Text(
                    stringResource(R.string.cloud_consent_terms, provider.displayName),
                    style = FrameflowTheme.typography.body,
                    color = colors.textSecondary,
                )
            }
        },
        confirmButton = {
            FfButton(text = stringResource(R.string.cloud_consent_allow), onClick = onAllow, compact = true)
        },
        dismissButton = {
            FfButton(text = stringResource(R.string.cloud_cancel), onClick = onCancel, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}
