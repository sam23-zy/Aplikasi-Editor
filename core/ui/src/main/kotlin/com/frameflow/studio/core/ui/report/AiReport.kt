package com.frameflow.studio.core.ui.report

import androidx.annotation.StringRes
import com.frameflow.studio.core.ui.R
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The AI features whose results can be reported, named in English for whoever reads the report. */
enum class ReportFeature(val english: String) {
    IMAGE("Image generation"),
    MUSIC("Music generation"),
    VIDEO("Video generation"),
    PHOTO_TO_VIDEO("Photo to video"),
    ERASE("Erase"),
    UPSCALE("Upscale"),
    ENHANCE("Enhance"),
    AUTO_EDIT("Auto Edit"),
}

/** Why a result is reported: shown in the person's language, sent in English. */
enum class ReportReason(@StringRes val label: Int, val english: String) {
    SEXUAL(R.string.report_reason_sexual, "Sexual content"),
    VIOLENCE(R.string.report_reason_violence, "Violence or gore"),
    HATE(R.string.report_reason_hate, "Hate or harassment"),
    DANGEROUS(R.string.report_reason_dangerous, "Dangerous or illegal"),
    OTHER(R.string.report_reason_other, "Something else"),
}

/** A result that can be reported: the [feature] and the [provider]'s [model] that made it, and the words it was made from, if any. */
data class ReportSubject(val feature: ReportFeature, val provider: String, val model: String, val prompt: String?)

/**
 * A report of [subject]: the [reason], the person's [details], their prompt only when they
 * [includePrompt], and the [appVersion] and UTC day ([dayUtc]) it is made on. It never holds the
 * result itself, a key or a file name.
 */
data class AiReport(
    val subject: ReportSubject,
    val reason: ReportReason,
    val details: String,
    val includePrompt: Boolean,
    val appVersion: String,
    val dayUtc: String,
) {
    /** What the report page's fields are filled with, by field id. */
    fun values(): Map<String, String> = mapOf(
        "title" to "Content report: ${subject.feature.english}",
        "feature" to subject.feature.english,
        "provider" to "${subject.provider} · ${subject.model}",
        "reason" to reason.english,
        "details" to details.take(MAX_DETAILS),
        "prompt" to if (includePrompt) subject.prompt.orEmpty().take(MAX_PROMPT) else "",
        "app" to "FRAMEFLOW Studio $appVersion, $dayUtc",
    )

    companion object {
        /** The most characters of details a report holds. */
        const val MAX_DETAILS = 500

        /** The most characters of a prompt a report holds, so the filled link stays within what GitHub takes. */
        const val MAX_PROMPT = 1_000

        private val DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT).withZone(ZoneOffset.UTC)

        /** The UTC day of [millis], as `yyyy-MM-dd`. */
        fun utcDay(millis: Long): String = DAY.format(Instant.ofEpochMilli(millis))
    }
}
