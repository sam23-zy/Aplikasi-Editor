package com.frameflow.studio.core.autoedit.ai

import java.util.Locale

/**
 * Gemini Nano's plan, written in short lines rather than JSON (P4):
 * - header lines `TITLE:`, `SUMMARY:`, `STYLE:`, `LOOK:`, `MUSIC:` and `ASPECT:`, in any case;
 * - a video's line: `<clip> <start> <end> [x<speed>] [transition] [sound] [zoom_in|zoom_out] [| text]`;
 * - a photo's line: `<clip> <seconds> [transition] [zoom_in|zoom_out] [| text]`.
 * Numbers may use a comma ("3,5") or an "s" ("3.5s"), and a range may be written "10.0-14.0".
 */
object NanoLines {
    private val HEADER = Regex("""^\s*[*#>\-\s]*(title|summary|style|look|music|aspect)\s*\**\s*[:=]\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val TIME = Regex("""([-+]?(?:\d+(?:[.,]\d+)?|[.,]\d+))(?:s|sec|secs)?""", RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""(\d+):(\d+(?:[.,]\d+)?)s?""", RegexOption.IGNORE_CASE)
    private val RANGE = Regex("""(.+?)[-–—](.+)""")
    private val SPEED = Regex("""[x×]\d+(?:[.,]\d+)?|\d+(?:[.,]\d+)?[x×]""", RegexOption.IGNORE_CASE)
    private val DASHES = setOf("-", "–", "—", "to")
    private val SOUND_ON = setOf("sound", "withsound", "audio", "soundon", "keepsound")
    private val SOUND_OFF = setOf("nosound", "mute", "muted", "silent", "soundoff")
    private val MOTIONS = setOf("zoomin", "zoomout")

    /** The plan in [text]; [photos] are the clip numbers that are photos. Null when no segment line reads. */
    fun read(text: String, photos: Set<Int>): EditAnswer? {
        val headers = mutableMapOf<String, String>()
        val segments = mutableListOf<AnswerSegment>()
        for (line in text.lines()) {
            val header = HEADER.matchEntire(line)
            if (header != null) {
                val value = header.groupValues[2].trim().trim('*').trim().removeSurrounding("\"")
                if (value.isNotEmpty()) headers.putIfAbsent(header.groupValues[1].lowercase(Locale.ROOT), value)
                continue
            }
            segment(line, photos)?.let(segments::add)
        }
        if (segments.isEmpty()) return null
        return EditAnswer(
            summary = headers["summary"],
            style = headers["style"],
            aspect = headers["aspect"],
            look = headers["look"],
            music = headers["music"],
            title = headers["title"],
            segments = segments,
        )
    }

    private fun segment(line: String, photos: Set<Int>): AnswerSegment? {
        val bar = line.indexOf('|')
        val words = if (bar >= 0) line.substring(0, bar) else line
        val text = if (bar >= 0) line.substring(bar + 1).trim().ifEmpty { null } else null
        val tokens = words.trim().trimStart('-', '*', '•', ' ').split(Regex("\\s+"))
            .map { it.trimEnd(',', ';') }
            .filter { it.isNotEmpty() }
            .toMutableList()
        if (tokens.firstOrNull()?.lowercase(Locale.ROOT)?.trimEnd(':', '.') == "clip") tokens.removeAt(0)
        val clip = tokens.removeFirstOrNull()?.trimEnd('.', ')', ':')?.toIntOrNull() ?: return null

        var start: Double? = null
        var end: Double? = null
        var seconds: Double? = null
        if (clip in photos) {
            seconds = tokens.firstOrNull()?.let(::time)?.also { tokens.removeAt(0) }
        } else {
            val first = tokens.removeFirstOrNull() ?: return null
            val range = RANGE.matchEntire(first)?.takeIf { time(it.groupValues[1]) != null && time(it.groupValues[2]) != null }
            if (range != null) {
                start = time(range.groupValues[1])
                end = time(range.groupValues[2])
            } else {
                start = time(first) ?: return null
                if (tokens.firstOrNull()?.lowercase(Locale.ROOT) in DASHES) tokens.removeAt(0)
                end = tokens.firstOrNull()?.let(::time)?.also { tokens.removeAt(0) }
            }
        }

        var speed: String? = null
        var transition: String? = null
        var sound: Boolean? = null
        var motion: String? = null
        for (token in tokens) {
            val key = idKey(token)
            when {
                SPEED.matches(token) -> if (speed == null) speed = Lenient.speed(token)
                key in SOUND_ON -> sound = true
                key in SOUND_OFF -> sound = false
                transition == null && key.firstOrNull()?.isLetter() == true -> transition = token
                motion == null && key in MOTIONS -> motion = token
            }
        }
        return AnswerSegment(clip, start, end, seconds, speed, transition, sound, text, null, null, null, motion)
    }

    /** A time written "3.5", "3,5", "3.5s" or "0:03.5"; null for anything else. */
    private fun time(token: String): Double? {
        CLOCK.matchEntire(token)?.let { return it.groupValues[1].toDouble() * 60 + it.groupValues[2].replace(',', '.').toDouble() }
        return TIME.matchEntire(token)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
    }
}
