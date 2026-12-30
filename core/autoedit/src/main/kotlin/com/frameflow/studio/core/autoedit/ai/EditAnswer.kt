package com.frameflow.studio.core.autoedit.ai

import java.util.Locale

/** The AI's answer as written: every value raw and nullable. AnswerChecker decides what is usable. */
data class EditAnswer(
    val summary: String?,
    val style: String?,
    val aspect: String?,
    val look: String?,
    val music: String?,
    val title: String?,
    val segments: List<AnswerSegment>,
)

/** One segment as written. Times are in seconds; [speed] is the plain number text ("0.5"). */
data class AnswerSegment(
    val clip: Int?,
    val startS: Double?,
    val endS: Double?,
    val seconds: Double?,
    val speed: String?,
    val transition: String?,
    val sound: Boolean?,
    val text: String?,
    val focusX: Double?,
    val focusY: Double?,
    val effect: String?,
    val motion: String?,
)

/**
 * An id for matching: lowercased (Locale.ROOT), keeping only letters, digits and ':'. "Dip Black",
 * "dip_black" and "DIP-BLACK" all give "dipblack"; "9 : 16" gives "9:16".
 */
fun idKey(text: String): String = buildString(text.length) {
    for (char in text.lowercase(Locale.ROOT)) if (char.isLetterOrDigit() || char == ':') append(char)
}
