package com.frameflow.studio.feature.autoedit

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.Intensity
import com.frameflow.studio.core.autoedit.plan.ItemOrder
import com.frameflow.studio.core.autoedit.plan.TransitionSet
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.TimeFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@get:StringRes
internal val AutoEditStyle.label: Int
    get() = when (this) {
        AutoEditStyle.CINEMATIC -> R.string.auto_edit_style_cinematic
        AutoEditStyle.TRAVEL -> R.string.auto_edit_style_travel
        AutoEditStyle.GAMING -> R.string.auto_edit_style_gaming
        AutoEditStyle.LIFESTYLE -> R.string.auto_edit_style_lifestyle
        AutoEditStyle.BIRTHDAY -> R.string.auto_edit_style_birthday
        AutoEditStyle.MEMORIES -> R.string.auto_edit_style_memories
        AutoEditStyle.SOCIAL_MEDIA -> R.string.auto_edit_style_social_media
        AutoEditStyle.PROFESSIONAL -> R.string.auto_edit_style_professional
        AutoEditStyle.FAST_MONTAGE -> R.string.auto_edit_style_fast_montage
        AutoEditStyle.MINIMAL -> R.string.auto_edit_style_minimal
        AutoEditStyle.MUSIC_SYNC -> R.string.auto_edit_style_music_sync
    }

/** Its test tag on the style row: `style_gaming`. */
internal val AutoEditStyle.tag: String get() = "style_${name.lowercase(Locale.ROOT)}"

@get:StringRes
internal val TransitionSet.label: Int
    get() = when (this) {
        TransitionSet.STYLE -> R.string.auto_edit_transitions_style
        TransitionSet.CUTS_ONLY -> R.string.auto_edit_transitions_cuts
        TransitionSet.SMOOTH -> R.string.auto_edit_transitions_smooth
        TransitionSet.DYNAMIC -> R.string.auto_edit_transitions_dynamic
        TransitionSet.GLITCH -> R.string.auto_edit_transitions_glitch
    }

@get:StringRes
internal val TransitionSet.detail: Int
    get() = when (this) {
        TransitionSet.STYLE -> R.string.auto_edit_transitions_style_detail
        TransitionSet.CUTS_ONLY -> R.string.auto_edit_transitions_cuts_detail
        TransitionSet.SMOOTH -> R.string.auto_edit_transitions_smooth_detail
        TransitionSet.DYNAMIC -> R.string.auto_edit_transitions_dynamic_detail
        TransitionSet.GLITCH -> R.string.auto_edit_transitions_glitch_detail
    }

@get:StringRes
internal val Intensity.label: Int
    get() = when (this) {
        Intensity.LOW -> R.string.auto_edit_intensity_low
        Intensity.MEDIUM -> R.string.auto_edit_intensity_medium
        Intensity.HIGH -> R.string.auto_edit_intensity_high
    }

@get:StringRes
internal val ItemOrder.label: Int
    get() = when (this) {
        ItemOrder.AS_PICKED -> R.string.auto_edit_order_picked
        ItemOrder.BY_DATE -> R.string.auto_edit_order_date
    }

/** "Auto", or the ratio itself ("9:16"), which reads the same in every language. */
@Composable
internal fun aspectLabel(choice: AspectChoice): String = choice.ratio?.toString() ?: stringResource(R.string.auto_edit_auto)

/** A length the person chose ("30 s"), or Auto with the plan's own length ("Auto · 0:28"). */
@Composable
internal fun durationLabel(seconds: Int?, planUs: Long?): String = when {
    seconds != null -> stringResource(R.string.auto_edit_seconds, seconds)
    planUs != null -> stringResource(R.string.auto_edit_duration_auto, TimeFormat.duration(planUs))
    else -> stringResource(R.string.auto_edit_auto)
}

/** "0:28 · 14 clips · 2 left out"; nothing is said of left-out items when there are none. */
@Composable
internal fun summaryText(summary: PlanSummary): String {
    val length = TimeFormat.duration(summary.durationUs)
    val clips = pluralStringResource(R.plurals.auto_edit_clips, summary.clips, summary.clips)
    return if (summary.leftOut == 0) {
        stringResource(R.string.auto_edit_summary, length, clips)
    } else {
        stringResource(R.string.auto_edit_summary_left_out, length, clips, pluralStringResource(R.plurals.auto_edit_left_out, summary.leftOut, summary.leftOut))
    }
}

/** A saved edit's name when it has no title: the style and today's date, "Travel · Dec 24, 2026". */
internal fun fallbackName(template: String, styleLabel: String, today: LocalDate, locale: Locale): String =
    String.format(locale, template, styleLabel, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(today))
