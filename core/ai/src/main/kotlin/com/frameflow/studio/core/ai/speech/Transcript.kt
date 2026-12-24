package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.model.TimeFormat

/** Words that were spoken together, from [startUs]. */
data class Paragraph(val startUs: Long, val text: String)

/** Turns heard words into a transcript to read and share. */
object Transcript {
    /** A pause this long starts a new paragraph. */
    const val PAUSE_US = 1_500_000L

    fun paragraphs(words: List<HeardWord>): List<Paragraph> {
        val groups = mutableListOf<MutableList<HeardWord>>()
        for (word in words.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }.sortedBy { it.startUs }) {
            val current = groups.lastOrNull()
            if (current == null || word.startUs - current.last().endUs >= PAUSE_US) groups += mutableListOf(word) else current += word
        }
        return groups.map { group -> Paragraph(group.first().startUs, group.joinToString(" ") { it.text }) }
    }

    /** Each paragraph after its time (`m:ss`, or `h:mm:ss`) and two spaces, a blank line between. */
    fun text(paragraphs: List<Paragraph>): String =
        paragraphs.joinToString("\n\n") { "${TimeFormat.duration(it.startUs)}  ${it.text}" }
}
