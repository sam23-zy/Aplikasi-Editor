package com.frameflow.studio.feature.templates

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiFeatureId

/** The template library ships with Auto Edit, so it arrives in Auto Edit's phase. */
private val TEMPLATES_PHASE = AiFeatureId.AUTO_EDIT.targetPhase

internal enum class TemplateCategory(@StringRes val label: Int) {
    TRENDING(R.string.templates_category_trending),
    CINEMATIC(R.string.templates_category_cinematic),
    GAMING(R.string.templates_category_gaming),
    TRAVEL(R.string.templates_category_travel),
    SOCIAL_MEDIA(R.string.templates_category_social_media),
    BUSINESS(R.string.templates_category_business),
    PHOTOGRAPHY(R.string.templates_category_photography),
    BIRTHDAY(R.string.templates_category_birthday),
    SLIDESHOW(R.string.templates_category_slideshow),
    INTRO_OUTRO(R.string.templates_category_intro_outro),
}

/**
 * The categories the template library will have, and a plain statement of when it arrives.
 * No sample templates are shown: none of them would work yet.
 */
@Composable
internal fun TemplatesScreen(modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    var category by rememberSaveable { mutableStateOf(TemplateCategory.TRENDING) }
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = stringResource(R.string.templates_title), large = true)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = spacing.xs)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.screen)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            TemplateCategory.entries.forEach { option ->
                FfChip(text = stringResource(option.label), selected = option == category, onClick = { category = option })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            FfEmptyState(
                icon = FfIcons.Templates,
                title = stringResource(R.string.templates_arrive, stringResource(category.label), TEMPLATES_PHASE),
                message = stringResource(R.string.templates_explained),
            )
        }
    }
}
