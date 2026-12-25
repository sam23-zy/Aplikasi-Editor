package com.frameflow.studio.core.ui.cloud

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.ui.R

/** Where speech is heard, chosen with two chips: on this phone, or by Groq. */
@Composable
fun HearWithChips(hearWith: HearWith, onChoose: (HearWith) -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.screen)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        FfChip(
            text = stringResource(R.string.cloud_on_this_phone),
            selected = hearWith == HearWith.PHONE,
            onClick = { onChoose(HearWith.PHONE) },
        )
        FfChip(
            text = AiProviderId.GROQ.displayName,
            selected = hearWith == HearWith.GROQ,
            onClick = { onChoose(HearWith.GROQ) },
        )
    }
}
