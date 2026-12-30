package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.MusicChoice
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject

/** The person's own track (a library track or a song from the phone): its length and tempo, when known. */
data class PersonMusic(val lengthUs: Long, val bpm: Float?)

/** Everything one request is made from. */
data class PromptInput(
    val clips: List<EditClip>,
    /** The pictures actually written. */
    val pictures: List<MediaKey>,
    /** The clips whose sound was written. */
    val sound: Set<Int>,
    val choices: EditChoices,
    val personMusic: PersonMusic?,
    /** The app's language, named in English ("Malay"). */
    val appLanguage: String,
    /** The summary of the edit being tried again. */
    val previous: String?,
)

sealed interface PromptPart {
    data class Text(val text: String) : PromptPart

    /** A picture or a clip's sound, which the client reads from the run's files. */
    data class Media(val key: MediaKey) : PromptPart
}

data class Prompt(val system: String, val parts: List<PromptPart>, val schema: JsonObject)

/**
 * The words of a request (design §5.3 and §6.1). Every number is written in Locale.ROOT, so a phone
 * that writes "12,5" still sends "12.5" (P18). Nothing that names a file goes in: no file name, uri,
 * id, date, place or size (§5.5).
 */
object EditPrompt {
    private const val YOU_CHOOSE = "you choose"

    fun build(input: PromptInput): Prompt {
        val parts = mutableListOf<PromptPart>(PromptPart.Text(request(input)))
        val pictures = input.pictures.filterNot { it.sound }.distinct().groupBy { it.clip }
        for (clip in input.clips) {
            for (key in pictures[clip.number].orEmpty().sortedBy { it.atUs ?: -1L }) {
                parts += PromptPart.Text(label(key))
                parts += PromptPart.Media(key)
            }
            if (clip.number in input.sound) {
                val key = MediaKey(clip.number, null, sound = true)
                parts += PromptPart.Text(label(key))
                parts += PromptPart.Media(key)
            }
        }
        return Prompt(system(input), parts, AnswerSchema.schema())
    }

    /** "[clip 3 · 12.0 s]", "[clip 5 · photo]", "[clip 3 · sound]", with one decimal in Locale.ROOT. */
    fun label(key: MediaKey): String = when {
        key.sound -> "[clip ${key.clip} · sound]"
        key.atUs == null -> "[clip ${key.clip} · photo]"
        else -> "[clip ${key.clip} · ${seconds(key.atUs)} s]"
    }

    /** The person's choices, each worded as an instruction or left to the AI. */
    fun choiceLines(choices: EditChoices, personMusic: PersonMusic?): List<String> = listOf(
        "Style: " + (choices.style?.let(BuildingBlocks::styleId) ?: YOU_CHOOSE),
        "Aspect: " + (choices.aspect?.let(BuildingBlocks::aspectId) ?: YOU_CHOOSE),
        "Length: " + (choices.lengthS?.let { "$it s" } ?: "$YOU_CHOOSE, between ${EditChoices.AI_MIN_S} s and ${EditChoices.AI_MAX_S} s"),
        "Music: " + music(choices.music, personMusic),
    )

    /**
     * One clip's facts: its number and kind, its upright shape, and for a video its length, frame
     * rate and sound; then its pick order and its rank by date when the phone knows it.
     */
    fun clipLine(clip: EditClip, soundSent: Boolean): String {
        val asset = clip.item.asset
        val facts = mutableListOf("Clip ${clip.number}: " + (if (clip.isPhoto) "photo" else "video"), shape(asset.displayWidth, asset.displayHeight))
        if (!clip.isPhoto) {
            facts += "${seconds(clip.lengthUs)} s"
            val fps = clip.item.analysis?.frameRate ?: asset.frameRate
            facts += if (fps != null && fps > 0f) "${fps.roundToInt()} fps" else "frame rate unknown"
            facts += when {
                !asset.hasAudio -> "no sound"
                soundSent -> "with sound"
                else -> "with sound (not included here)"
            }
        }
        facts += "pick order ${clip.number}"
        clip.dateRank?.let { facts += "date rank $it" }
        return facts.joinToString(", ")
    }

    /** Where the title, texts and summary take their language from (R18). */
    fun languageRule(description: String, appLanguage: String): String =
        if (description.isEmpty()) {
            "Write the title, the texts and the summary in $appLanguage."
        } else {
            "Write the title, the texts and the summary in the same language as the person's description. " +
                "If you can't tell its language, use $appLanguage."
        }

    private fun request(input: PromptInput): String = buildString {
        val description = cleanDescription(input.choices.description)
        appendLine("Make the edit.")
        appendLine(if (description.isEmpty()) "The person's description: none" else "The person's description: \"$description\"")
        choiceLines(input.choices, input.personMusic).forEach(::appendLine)
        appendLine("Clips, numbered in the order the person picked them (date rank 1 was taken first):")
        input.clips.forEach { appendLine(clipLine(it, soundSent = it.number in input.sound)) }
        val previous = input.previous?.trim().orEmpty()
        if (previous.isNotEmpty()) {
            appendLine("Last time you made: $previous")
            appendLine("Make a clearly different version this time: other moments, another order and another feel.")
        }
    }.trimEnd()

    private fun system(input: PromptInput): String = buildString {
        val description = cleanDescription(input.choices.description)
        appendLine("You are a skilled video editor. From the person's clips you make one finished short edit, ready to share.")
        appendLine()
        appendLine("How to work:")
        appendLine("- Read the person's description first and follow it, then follow their choices.")
        appendLine(
            "- You see each video as pictures labelled with its clip number and the time in that clip, such as \"[clip 3 · 12.0 s]\", " +
                "and each photo labelled such as \"[clip 5 · photo]\". When a clip's sound is included, it is labelled \"[clip 3 · sound]\".",
        )
        appendLine("- Pick the best moments: faces, action, emotion, and speech worth keeping. Avoid shaky, blurred or dark parts.")
        appendLine("- Tell a story with a beginning, a middle and an end. Pace the cuts to the music's tempo and to the length asked for.")
        appendLine("- Use only the clips, times and building blocks given here. Never invent clips or times, and never use the same moment twice.")
        appendLine()
        appendLine("Your answer:")
        appendLine("- segments: the edit's moments in play order, each naming its clip by number.")
        appendLine("- A video's segment has start and end, in seconds within that clip as its labels give them, at least 0.4 s apart.")
        appendLine("- A photo's segment has seconds: its time on screen, from 0.8 to 6.")
        appendLine("- speed: 1 is normal; 0.5 is slow motion, only for clips at 50 fps or more; 0.75 is gentle slow motion; 1.5 and 2 are faster.")
        appendLine(
            "- The edit lasts as long as its segments play: (end - start) / speed for each video's segment and seconds for each photo's, " +
                "less about 0.5 s for each transition.",
        )
        appendLine("- transition: how a segment begins: cut, or one of the transitions below. The first segment's is not used.")
        appendLine("- sound: true keeps the clip's own sound, such as speech, laughter or cheering, under the music; false mutes it.")
        appendLine(
            "- focus_x and focus_y: the point that must stay in frame when the picture is cropped to the edit's shape, " +
                "from 0 to 1 across and down the upright picture; the centre is 0.5, 0.5.",
        )
        appendLine("- effect: one of the effects below, or none. motion, for photos: zoom_in, zoom_out or none.")
        appendLine("- text: optional words on screen during a segment. title: shown at the start, or empty. Both are 40 characters at most: keep them short and few.")
        appendLine("- look: one of the looks below, or none, for the whole edit. style: the style below that fits the edit; it sets the title's look.")
        appendLine("- music and aspect: used only when the person left them to you.")
        appendLine("- summary: one sentence for the person about the edit you made.")
        appendLine("- " + languageRule(description, input.appLanguage))
        appendLine()
        appendLine("Building blocks:")
        appendLine("Transitions: " + BuildingBlocks.TRANSITIONS.keys.joinToString(", "))
        appendLine("Looks: " + BuildingBlocks.LOOKS.joinToString(", "))
        appendLine("Effects: " + BuildingBlocks.EFFECTS.keys.joinToString(", "))
        appendLine("Aspects: " + BuildingBlocks.ASPECTS.keys.joinToString(", "))
        appendLine("Speeds: " + BuildingBlocks.SPEEDS.keys.joinToString(", "))
        appendLine("Styles:")
        BuildingBlocks.STYLES.values.forEach { appendLine("- " + BuildingBlocks.styleLine(it)) }
        appendLine("Tracks:")
        BuildingBlocks.TRACKS.values.forEach { appendLine("- " + BuildingBlocks.trackLine(it)) }
    }.trimEnd()

    private fun music(music: MusicChoice?, personMusic: PersonMusic?): String = when (music) {
        null -> "$YOU_CHOOSE a track or none"
        MusicChoice.None -> "none"
        is MusicChoice.Library -> music.trackId
        is MusicChoice.Phone -> buildString {
            append("the person's own song")
            if (personMusic != null) {
                append(", ${BuildingBlocks.minutes(personMusic.lengthUs)} long")
                personMusic.bpm?.takeIf { it.isFinite() && it > 0f }?.let { append(", ${it.roundToInt()} bpm") }
            }
        }
    }

    private fun shape(width: Int, height: Int): String = when {
        width <= 0 || height <= 0 -> "size unknown"
        height > width -> "${width}x$height portrait"
        width > height -> "${width}x$height landscape"
        else -> "${width}x$height square"
    }

    private fun seconds(us: Long): String = String.format(Locale.ROOT, "%.1f", us / 1_000_000.0)
}
