package com.frameflow.studio.feature.autoedit.template

import com.frameflow.studio.core.model.AspectRatio

/** Where the template screen is: finding its template, told it is gone, or showing it. */
internal sealed interface TemplateStage {
    data object Loading : TemplateStage

    /** No template has the route's id: a saved one was deleted. */
    data object Missing : TemplateStage

    data object Ready : TemplateStage
}

/**
 * The template screen: the template's [name], its length at ×1, how many clips the person adds
 * ([mediaSlots]), its music's title (null without music, or when it could not be made), and its
 * preview. [building] is true until the preview's first composition is made or cannot be.
 */
internal data class TemplateUiState(
    val stage: TemplateStage,
    val name: String,
    val lengthUs: Long,
    val mediaSlots: Int,
    val musicTitle: String?,
    val frame: AspectRatio,
    val isPlaying: Boolean,
    val positionUs: Long,
    val preparingMusic: Boolean,
    val building: Boolean,
)

internal sealed interface TemplateEffect {
    /** Opens the gallery to pick up to [slots] items for the template [templateId]. */
    data class UseTemplate(val templateId: String, val slots: Int) : TemplateEffect

    /** The template's music could not be made, so the preview plays without it. */
    data object MusicFailed : TemplateEffect
}
