package com.frameflow.studio.core.model

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Words shown from [startUs] until [endUs], as a subtitle file holds them. */
data class Cue(val startUs: Long, val endUs: Long, val text: String)

/** The cues read from a subtitle file, and how many of its cues could not be used. */
data class SrtFile(val cues: List<Cue>, val skipped: Int)

/** A subtitle file larger than [Srt.MAX_BYTES]; it is not read. */
class SrtTooLargeException : Exception("Subtitle files over ${Srt.MAX_BYTES} bytes are not read")

/** Reads and writes SubRip (.srt) subtitle files. */
object Srt {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_CUES = 5_000
    const val MAX_CUE_CHARS = TextClip.MAX_CUE_TEXT

    private val TIME_LINE = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val TAG = Regex("""<[^>]*>|\{\\[^}]*\}""")

    /**
     * The cues of an SRT file, read leniently: UTF-16 with a byte-order mark, UTF-8, or else
     * Windows-1252; blank lines and cue numbers may be missing; tags are removed. Blank cues, cues
     * that end before they start or hold more than [MAX_CUE_CHARS] characters, and cues past
     * [MAX_CUES] are skipped and counted. Overlaps are settled as [arrangeCues] does.
     *
     * @throws SrtTooLargeException for a file over [MAX_BYTES].
     */
    fun parse(bytes: ByteArray): SrtFile {
        if (bytes.size > MAX_BYTES) throw SrtTooLargeException()
        val lines = decode(bytes).lines()
        val timeLines = lines.indices.mapNotNull { index -> TIME_LINE.matchAt(lines[index].trim(), 0)?.let { index to it } }
        var skipped = 0
        val cues = ArrayList<Cue>()
        timeLines.forEachIndexed { n, (lineIndex, time) ->
            val isLast = n == timeLines.lastIndex
            var block = lines.subList(lineIndex + 1, if (isLast) lines.size else timeLines[n + 1].first)
                .map { it.trim() }
                .dropLastWhile { it.isEmpty() }
            if (!isLast && block.lastOrNull()?.all { it.isDigit() } == true) block = block.dropLast(1)
            val text = block.map { it.replace(TAG, "").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            val startUs = time.microsecondsAt(1)
            val endUs = time.microsecondsAt(5)
            if (text.isEmpty() || endUs <= startUs || text.codePointCount(0, text.length) > MAX_CUE_CHARS) {
                skipped++
            } else {
                cues += Cue(startUs, endUs, text)
            }
        }
        val (arranged, dropped) = arrangeCues(cues.map { Unit to it }) { _, _ -> }
        return SrtFile(arranged.map { it.second }, skipped + dropped)
    }

    /** [cues] as an SRT file: numbered from 1, with comma milliseconds and CRLF line ends; blank cues are left out. */
    fun write(cues: List<Cue>): String = buildString {
        var number = 0
        for (cue in cues) {
            val lines = cue.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            number++
            append(number).append("\r\n")
            append(timestamp(cue.startUs)).append(" --> ").append(timestamp(cue.endUs)).append("\r\n")
            lines.forEach { append(it).append("\r\n") }
            append("\r\n")
        }
    }

    private fun decode(bytes: ByteArray): String {
        fun startsWith(vararg prefix: Int) = bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it].toByte() }
        return when {
            startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> {
                val offset = if (startsWith(0xEF, 0xBB, 0xBF)) 3 else 0
                try {
                    Charsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
                        .toString()
                } catch (_: CharacterCodingException) {
                    String(bytes, offset, bytes.size - offset, Charset.forName("windows-1252"))
                }
            }
        }
    }

    /** The time in groups [first]..first+3 of a time line: hours, minutes, seconds and a fraction read as milliseconds. */
    private fun MatchResult.microsecondsAt(first: Int): Long {
        val hours = groupValues[first].toLong()
        val minutes = groupValues[first + 1].toLong()
        val seconds = groupValues[first + 2].toLong()
        val millis = groupValues[first + 3].padEnd(3, '0').toLong()
        return (((hours * 60 + minutes) * 60 + seconds) * 1_000 + millis) * 1_000
    }

    private fun timestamp(us: Long): String {
        val ms = (us / 1_000).coerceAtLeast(0)
        fun two(value: Long) = value.toString().padStart(2, '0')
        return "${two(ms / 3_600_000)}:${two(ms / 60_000 % 60)}:${two(ms / 1_000 % 60)},${(ms % 1_000).toString().padStart(3, '0')}"
    }
}

/**
 * Cues ready to show, each with the key it came with: every cue lasts at least [MIN_CLIP_US] and at
 * most [MAX_ITEM_US], in start order. A cue overlapping the next ends where the next starts; when
 * that would leave it shorter than [MIN_CLIP_US] the two become one cue, from the earlier start to
 * the later end, with both texts on separate lines and the key from [joinKeys]. When their words
 * together would be too long, the earlier one keeps [MIN_CLIP_US] and the later one starts after
 * it instead. Past [Srt.MAX_CUES] the rest are left out; the second value counts them.
 */
internal fun <K> arrangeCues(entries: List<Pair<K, Cue>>, joinKeys: (K, K) -> K): Pair<List<Pair<K, Cue>>, Int> {
    val sorted = entries
        .map { (key, cue) -> key to cue.copy(endUs = cue.endUs.coerceAtLeast(cue.startUs + MIN_CLIP_US).coerceAtMost(cue.startUs + MAX_ITEM_US)) }
        .sortedBy { it.second.startUs }
    val arranged = ArrayList<Pair<K, Cue>>(sorted.size)
    for ((key, cue) in sorted) {
        val last = arranged.lastOrNull()
        if (last == null || last.second.endUs <= cue.startUs) {
            arranged += key to cue
            continue
        }
        val (lastKey, previous) = last
        if (cue.startUs - previous.startUs >= MIN_CLIP_US) {
            arranged[arranged.lastIndex] = lastKey to previous.copy(endUs = cue.startUs)
            arranged += key to cue
            continue
        }
        val text = listOf(previous.text, cue.text).filter { it.isNotBlank() }.joinToString("\n")
        if (text.codePointCount(0, text.length) <= Srt.MAX_CUE_CHARS) {
            val endUs = maxOf(previous.endUs, cue.endUs).coerceAtMost(previous.startUs + MAX_ITEM_US)
            arranged[arranged.lastIndex] = joinKeys(lastKey, key) to Cue(previous.startUs, endUs, text)
        } else {
            val splitUs = previous.startUs + MIN_CLIP_US
            arranged[arranged.lastIndex] = lastKey to previous.copy(endUs = splitUs)
            arranged += key to Cue(splitUs, maxOf(cue.endUs, splitUs + MIN_CLIP_US), cue.text)
        }
    }
    val kept = arranged.take(Srt.MAX_CUES)
    return kept to arranged.size - kept.size
}
