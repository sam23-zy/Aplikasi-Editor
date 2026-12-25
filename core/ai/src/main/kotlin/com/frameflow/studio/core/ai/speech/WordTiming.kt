package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.engine.HeardWord
import kotlin.math.roundToLong

/**
 * A word as the recogniser gives it: [startMs] after the start of the sound it was given, and
 * [endMs] when the recogniser says where it ends.
 */
data class TimedText(val text: String, val startMs: Long, val endMs: Long? = null)

/** Gives recognised words an end, and puts them on the project's timeline. */
object WordTiming {
    /** A word ends where the next begins, when that is no more than this later. */
    const val JOIN_MS = 1_000L

    /** Otherwise a word lasts this long a letter, within [MIN_WORD_MS]..[MAX_WORD_MS]. */
    const val MS_PER_LETTER = 60L
    const val MIN_WORD_MS = 200L
    const val MAX_WORD_MS = 800L

    /**
     * [words] heard in a window starting [windowStartUs] into [item] (from its source start), on
     * the timeline: a word ends where the recogniser said (never before it starts), else at the next
     * one's start when that is within [JOIN_MS], else after a time by its length; item time t lands
     * at `timelineStartUs + t / speed`. Words from the item's end on are dropped, and one crossing
     * it stops there.
     */
    fun timeline(words: List<TimedText>, windowStartUs: Long, item: SpeechItem): List<HeardWord> {
        val sorted = words.map { it.copy(text = it.text.trim(), startMs = it.startMs.coerceAtLeast(0)) }
            .filter { it.text.isNotEmpty() }
            .sortedBy { it.startMs }
        return sorted.mapIndexedNotNull { index, word ->
            val nextStartMs = sorted.getOrNull(index + 1)?.startMs
            val endMs = if (word.endMs != null) {
                word.endMs.coerceAtLeast(word.startMs)
            } else if (nextStartMs != null && nextStartMs > word.startMs && nextStartMs - word.startMs <= JOIN_MS) {
                nextStartMs
            } else {
                word.startMs + (MS_PER_LETTER * word.text.count(Char::isLetterOrDigit)).coerceIn(MIN_WORD_MS, MAX_WORD_MS)
            }
            val startUs = windowStartUs + word.startMs * 1_000
            if (startUs >= item.sourceLengthUs) return@mapIndexedNotNull null
            val endUs = (windowStartUs + endMs * 1_000).coerceAtMost(item.sourceLengthUs)
            HeardWord(word.text, item.onTimeline(startUs), item.onTimeline(endUs).coerceAtMost(item.timelineEndUs))
        }
    }

    private fun SpeechItem.onTimeline(itemUs: Long): Long = timelineStartUs + (itemUs / speed.toDouble()).roundToLong()
}
