package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.model.Cue
import com.frameflow.studio.core.model.Srt

/** Groups heard words into caption cues. */
object CaptionCues {
    /** A pause this long starts a new cue. */
    const val GAP_US = 600_000L
    const val MAX_WORDS = 7
    const val MAX_CHARS = 42
    const val MAX_CUE_US = 3_500_000L

    /** A cue shows at least this long, unless the next one starts sooner. */
    const val MIN_CUE_US = 600_000L

    private val SENTENCE_END = charArrayOf('.', '!', '?')

    /**
     * [words] as cues. A new cue starts after a pause of [GAP_US], when the cue has [MAX_WORDS]
     * words, would pass [MAX_CHARS] characters or last more than [MAX_CUE_US], or after a word
     * that ends a sentence. Each cue lasts at least [MIN_CUE_US], stretched into the gap but never
     * past the next cue's start. At most [Srt.MAX_CUES] cues.
     */
    fun group(words: List<HeardWord>): List<Cue> {
        val groups = mutableListOf<MutableList<HeardWord>>()
        for (word in words.map { it.copy(text = it.text.trim().take(Srt.MAX_CUE_CHARS)) }.filter { it.text.isNotEmpty() }.sortedBy { it.startUs }) {
            val current = groups.lastOrNull()
            if (current == null || startsNewCue(current, word)) groups += mutableListOf(word) else current += word
        }
        val cues = groups.map { group -> Cue(group.first().startUs, group.maxOf { it.endUs }, group.joinToString(" ") { it.text }) }
        return cues.mapIndexed { index, cue ->
            val nextStartUs = cues.getOrNull(index + 1)?.startUs ?: Long.MAX_VALUE
            cue.copy(endUs = maxOf(cue.endUs, cue.startUs + MIN_CUE_US).coerceAtMost(nextStartUs))
        }.take(Srt.MAX_CUES)
    }

    private fun startsNewCue(current: List<HeardWord>, word: HeardWord): Boolean {
        // Two cues never start together: a word heard with the cue's first stays with it.
        if (word.startUs <= current.first().startUs) return false
        val last = current.last()
        val joinedLength = current.sumOf { it.text.length + 1 } + word.text.length
        return word.startUs - last.endUs >= GAP_US ||
            current.size >= MAX_WORDS ||
            joinedLength > MAX_CHARS ||
            word.endUs - current.first().startUs > MAX_CUE_US ||
            last.text.last() in SENTENCE_END
    }
}
