package com.frameflow.studio.feature.autoedit

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.ai.autoedit.RunFailure
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.ai.autoedit.UsedEngine
import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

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

/** "Auto", or the ratio itself ("9:16"), which reads the same in every language. */
@Composable
internal fun aspectLabel(choice: AspectChoice): String = choice.ratio?.toString() ?: stringResource(R.string.auto_edit_auto)

/** A saved edit's name when it has no title: the style and today's date, "Travel · Dec 24, 2026". */
internal fun fallbackName(template: String, styleLabel: String, today: LocalDate, locale: Locale): String =
    String.format(locale, template, styleLabel, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(today))

/** A chosen length: "45 s", "1 min", "1 min 30 s". */
@Composable
internal fun lengthLabel(seconds: Int): String {
    val minutes = seconds / SECONDS_PER_MINUTE
    val rest = seconds % SECONDS_PER_MINUTE
    return when {
        minutes == 0 -> stringResource(R.string.auto_edit_seconds, seconds)
        rest == 0 -> stringResource(R.string.auto_edit_minutes, minutes)
        else -> stringResource(R.string.auto_edit_minutes_seconds, minutes, rest)
    }
}

/** The name of music as a row shows it: a track's title, a song's name, or None. */
@Composable
internal fun musicLabel(choice: MusicChoice): String = when (choice) {
    is MusicChoice.Library -> MusicTrack.byId(choice.trackId)?.title ?: stringResource(R.string.auto_edit_none)
    is MusicChoice.Phone -> choice.name.ifBlank { stringResource(R.string.auto_edit_phone_song) }
    MusicChoice.None -> stringResource(R.string.auto_edit_none)
}

/** Gemini with its model ("Gemini · Gemini 3.0 Flash", or "Gemini" until the model is known), or Gemini Nano on this phone. */
@Composable
internal fun engineLabel(engine: EditEngine, geminiModel: String?): String = when (engine) {
    EditEngine.GEMINI -> geminiModel?.let { stringResource(R.string.auto_edit_gemini_model, it) } ?: stringResource(R.string.auto_edit_gemini)
    EditEngine.NANO -> stringResource(R.string.auto_edit_nano)
}

/** Which AI made an edit, as the result's line ends: "Gemini" or "Gemini Nano". */
@Composable
internal fun madeByLabel(used: UsedEngine): String = stringResource(
    when (used.engine) {
        EditEngine.GEMINI -> R.string.auto_edit_gemini
        EditEngine.NANO -> R.string.auto_edit_nano_short
    },
)

/** The name FRAMEFLOW gives the built-in look [id], as the editor's looks are named; null for one it does not know. */
@StringRes
internal fun lookLabel(id: String): Int? = when (id) {
    "vivid" -> R.string.auto_edit_look_vivid
    "warm" -> R.string.auto_edit_look_warm
    "cool" -> R.string.auto_edit_look_cool
    "film" -> R.string.auto_edit_look_film
    "fade" -> R.string.auto_edit_look_fade
    "mono" -> R.string.auto_edit_look_mono
    "noir" -> R.string.auto_edit_look_noir
    "teal_orange" -> R.string.auto_edit_look_teal_orange
    "vintage" -> R.string.auto_edit_look_vintage
    "pastel" -> R.string.auto_edit_look_pastel
    "dusk" -> R.string.auto_edit_look_dusk
    "matte" -> R.string.auto_edit_look_matte
    else -> null
}

/** What the run is doing, with its real counts (design §4.4). Sizes are megabytes, with one decimal in the app's language. */
@Composable
internal fun stepText(step: WorkStep): String = when (step) {
    WorkStep.Building -> stringResource(R.string.auto_edit_building)
    is WorkStep.Run -> when (val stage = step.stage) {
        is RunStage.Preparing -> if (stage.total > 0) {
            stringResource(R.string.auto_edit_preparing, stage.done, stage.total)
        } else {
            stringResource(R.string.auto_edit_preparing_start)
        }
        is RunStage.Downloading -> stringResource(R.string.auto_edit_downloading, (stage.progress.coerceIn(0f, 1f) * PERCENT).roundToInt())
        is RunStage.Sending -> stringResource(R.string.auto_edit_sending, stage.sent / BYTES_PER_MB, stage.total / BYTES_PER_MB)
        is RunStage.Looking -> stringResource(R.string.auto_edit_looking_at_pictures, stage.done, stage.total)
        is RunStage.Thinking -> stringResource(R.string.auto_edit_thinking)
    }
}

/** How far [step] is, from 0 to 1; null where it has no count, as while the AI edits. */
internal fun stepProgress(step: WorkStep): Float? = when (step) {
    WorkStep.Building -> null
    is WorkStep.Run -> when (val stage = step.stage) {
        is RunStage.Preparing -> stage.done.toFloat().takeIf { stage.total > 0 }?.div(stage.total)
        is RunStage.Downloading -> stage.progress.coerceIn(0f, 1f)
        is RunStage.Sending -> stage.sent.toFloat().takeIf { stage.total > 0 }?.div(stage.total)
        is RunStage.Looking -> stage.done.toFloat().takeIf { stage.total > 0 }?.div(stage.total)
        is RunStage.Thinking -> null
    }
}

/** Why the edit was not made (design §4.6): the cloud's own words for Gemini, else Auto Edit's. */
@Composable
internal fun failureText(failure: RunFailure): String = when (failure) {
    is RunFailure.Cloud -> cloudErrorText(failure.error, AiProviderId.GEMINI)
    RunFailure.Unusable -> stringResource(R.string.auto_edit_unusable)
    is RunFailure.Nano -> stringResource(
        when (failure.error) {
            NanoError.BUSY -> R.string.auto_edit_nano_busy
            NanoError.FAILED -> R.string.auto_edit_nano_failed
            NanoError.DOWNLOAD_FAILED -> R.string.auto_edit_nano_download_failed
            NanoError.REFUSES_PICTURES, NanoError.NOT_AVAILABLE -> R.string.auto_edit_nano_missing
        },
    )
}

/** Gemini Nano can't make edits on this phone at all, so trying again can't help: another AI is chosen in Setup instead. */
internal val RunFailure.nanoMissing: Boolean
    get() = this is RunFailure.Nano && (error == NanoError.REFUSES_PICTURES || error == NanoError.NOT_AVAILABLE)

/** A refusal Settings › AI providers can put right: the key, its credits, the monthly limit or consent. */
internal val RunFailure.fixedInSettings: Boolean
    get() = this is RunFailure.Cloud && when (error) {
        CloudError.NoKey, CloudError.EnterKeyAgain, CloudError.KeyRejected, CloudError.NoCredits, is CloudError.LimitReached, CloudError.NeedsConsent -> true
        else -> false
    }

private const val SECONDS_PER_MINUTE = 60
private const val PERCENT = 100
private const val BYTES_PER_MB = 1_000_000.0
