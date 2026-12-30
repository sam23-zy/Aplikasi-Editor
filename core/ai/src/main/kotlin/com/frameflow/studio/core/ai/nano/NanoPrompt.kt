package com.frameflow.studio.core.ai.nano

import com.frameflow.studio.core.autoedit.ai.BuildingBlocks
import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PictureNote
import com.frameflow.studio.core.autoedit.ai.PictureNotes
import com.frameflow.studio.core.autoedit.ai.PromptInput
import com.frameflow.studio.core.autoedit.ai.cleanDescription

/**
 * Gemini Nano's two requests (design §6.2): a short note on each picture, then one plan in the short
 * lines `NanoLines` reads (P4), from the notes rather than the pictures. Nano hears no sound and
 * places nothing in the frame, so the plan asks for neither. Numbers are written in Locale.ROOT (P18).
 */
object NanoPrompt {
    const val DESCRIBE_WORDS = PictureNotes.MAX_WORDS
    const val MAX_SEGMENTS = 12

    /** The tokens a request may hold when the model can't say. */
    const val DEFAULT_TOKEN_LIMIT = 4_000

    private const val NOT_DESCRIBED = "(not described)"

    fun describe(): String =
        "This is a picture from someone's video or photos. In at most $DESCRIBE_WORDS words of English, say what it shows. " +
            "Then score from 0 to 10 how good a moment it is for a short edit: 0 for blurred, dark or empty, 10 for sharp, well lit and full of life. " +
            "Answer with JSON only, like this: {\"d\": \"two friends laughing on a beach at sunset\", \"s\": 8}"

    /** The plan request: the clips' facts, each kept picture's label with its note and score, the choices and the line format of NanoLines. */
    fun plan(input: PromptInput, notes: Map<MediaKey, PictureNote>, keep: Set<MediaKey>): String = buildString {
        val choices = input.choices
        val description = cleanDescription(choices.description)
        appendLine("You are a skilled video editor. Plan one short edit, ready to share, from the person's clips.")
        appendLine(if (description.isEmpty()) "The person's description: none" else "The person's description: \"$description\"")
        appendLine("Follow the description first, then the person's choices:")
        EditPrompt.choiceLines(choices, input.personMusic).forEach(::appendLine)
        appendLine("Clips, numbered in the order the person picked them (date rank 1 was taken first):")
        input.clips.forEach { appendLine(EditPrompt.clipLine(it, soundSent = false)) }
        val shown = input.pictures.filter { !it.sound && it in keep }.distinct().sortedWith(compareBy({ it.clip }, { it.atUs ?: -1L }))
        if (shown.isNotEmpty()) {
            appendLine("What pictures of the clips show, each with a score from 0 to 10 for how good a moment it is:")
            for (key in shown) {
                val note = notes[key]
                appendLine(EditPrompt.label(key) + " " + (note?.let { "${it.description} (${it.score})" } ?: NOT_DESCRIBED))
            }
        }
        val previous = input.previous?.trim().orEmpty()
        if (previous.isNotEmpty()) {
            appendLine("Last time you made: $previous")
            appendLine("Make a clearly different version this time: other moments, another order and another feel.")
        }
        appendLine()
        appendLine("Write the plan in these lines and nothing else:")
        appendLine("TITLE: a short title shown at the start, or nothing")
        appendLine("SUMMARY: one sentence for the person about the edit you made")
        if (choices.style == null) appendLine("STYLE: the style below that fits the edit")
        appendLine("LOOK: one of ${BuildingBlocks.LOOKS.joinToString(", ")}, or none")
        if (choices.music == null) appendLine("MUSIC: one of the tracks below, or none")
        if (choices.aspect == null) appendLine("ASPECT: one of ${BuildingBlocks.ASPECTS.keys.joinToString(", ")}")
        appendLine("Then one line for each moment, in play order, at most $MAX_SEGMENTS:")
        appendLine("A video's moment: clip start end xspeed transition sound | text. For example: 1 2.0 5.5 x1 cut sound | Good morning")
        appendLine("A photo's moment: clip seconds transition motion | text. For example: 2 3.0 dissolve zoom_in")
        appendLine("Rules:")
        appendLine("- start and end are seconds within the clip, as the pictures' labels give them, at least 0.4 s apart. A photo shows for 0.8 to 6 seconds.")
        appendLine("- speed: x1 is normal; x0.5 is slow motion, only for clips at 50 fps or more; x0.75 is gentle slow motion; x1.5 and x2 are faster.")
        appendLine("- transition: how the moment begins: cut, or one of ${BuildingBlocks.TRANSITIONS.keys.joinToString(", ")}. Write one on every line.")
        appendLine("- sound keeps the clip's own sound, such as speech or laughter, under the music; nosound mutes it.")
        appendLine("- motion, for photos only: zoom_in, zoom_out or none.")
        appendLine("- text after | is optional words on screen, 40 characters at most. Keep texts short and few.")
        appendLine("- Pick the best moments and tell a story with a beginning, a middle and an end, in the length asked for.")
        appendLine("- Use only these clips and times, and never the same moment twice.")
        appendLine("- " + EditPrompt.languageRule(description, input.appLanguage))
        if (choices.style == null) {
            appendLine("Styles:")
            BuildingBlocks.STYLES.values.forEach { appendLine("- " + BuildingBlocks.styleLine(it)) }
        }
        if (choices.music == null) {
            appendLine("Tracks:")
            BuildingBlocks.TRACKS.values.forEach { appendLine("- " + BuildingBlocks.trackLine(it)) }
        }
    }.trimEnd()
}
