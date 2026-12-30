package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.model.AspectChoice
import kotlinx.serialization.Serializable

/** Which AI makes the edit: Gemini with the person's key, or Gemini Nano on the phone. */
@Serializable
enum class EditEngine { GEMINI, NANO }

/**
 * What the person chose in Setup. A null value means the AI chooses; a null [engine] means the
 * default engine. [description] is kept as typed and cleaned with [cleanDescription] when sent.
 */
@Serializable
data class EditChoices(
    val description: String = "",
    val style: AutoEditStyle? = null,
    val aspect: AspectChoice? = null,
    val lengthS: Int? = null,
    val music: MusicChoice? = null,
    val engine: EditEngine? = null,
) {
    companion object {
        const val DESCRIPTION_MAX = 300

        /** The lengths the person can choose, in seconds. */
        val LENGTHS = listOf(15, 30, 45, 60, 90, 180)

        /** The shortest and longest edit the AI may make when it chooses the length, in seconds. */
        const val AI_MIN_S = 5
        const val AI_MAX_S = 180

        val ASPECTS = listOf(AspectChoice.R9_16, AspectChoice.R16_9, AspectChoice.R1_1, AspectChoice.R4_5, AspectChoice.R21_9)
    }
}

/**
 * [text] as it is sent: control characters become spaces, runs of white space one space, the ends
 * trimmed; then cut to [EditChoices.DESCRIPTION_MAX] characters without splitting a surrogate pair.
 */
fun cleanDescription(text: String): String {
    val spaced = buildString(text.length) {
        for (char in text) append(if (char.isISOControl() || char.isWhitespace()) ' ' else char)
    }
    val tidy = spaced.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    if (tidy.length <= EditChoices.DESCRIPTION_MAX) return tidy
    val cut = if (tidy[EditChoices.DESCRIPTION_MAX - 1].isHighSurrogate()) EditChoices.DESCRIPTION_MAX - 1 else EditChoices.DESCRIPTION_MAX
    return tidy.substring(0, cut).trimEnd()
}
