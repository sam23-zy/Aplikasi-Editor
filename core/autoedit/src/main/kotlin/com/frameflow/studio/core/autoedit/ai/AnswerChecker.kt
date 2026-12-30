package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.model.EffectKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** No answer is used unchecked (design §7, R8). */
object AnswerChecker {
    const val MIN_SEGMENT_US = 400_000L
    const val PHOTO_MIN_US = 800_000L
    const val PHOTO_MAX_US = 6_000_000L
    const val PHOTO_DEFAULT_US = 2_500_000L
    const val HALF_SPEED_FPS = 50f
    const val TEXT_MAX = 40
    const val SUMMARY_MAX = 200

    private const val HALF_SPEED = 0.5f
    private const val GENTLE_SLOW = 0.75f

    private val TRANSITIONS = BuildingBlocks.TRANSITIONS.mapKeys { idKey(it.key) }
    private val LOOKS = BuildingBlocks.LOOKS.associateBy(::idKey)
    private val EFFECTS = BuildingBlocks.EFFECTS.mapKeys { idKey(it.key) }
    private val STYLES = BuildingBlocks.STYLES.mapKeys { idKey(it.key) }
    private val TRACKS = BuildingBlocks.TRACKS.mapKeys { idKey(it.key) }
    private val ASPECTS = BuildingBlocks.ASPECTS.mapKeys { idKey(it.key) }
    private val SPEEDS = BuildingBlocks.SPEEDS.values.sorted()

    /** §7's rules 1–5 and 7–10, and 12 (null when nothing valid is left). Rules 6 and 11 are the builder's (P6). */
    fun check(answer: EditAnswer, clips: List<EditClip>, choices: EditChoices): CheckedEdit? {
        val byNumber = clips.associateBy { it.number }
        val kept = mutableListOf<CheckedSegment>()
        val photosUsed = mutableSetOf<Int>()
        for (segment in answer.segments) {
            val clip = segment.clip?.let(byNumber::get)?.takeIf { it.item.analysis != null } ?: continue
            val checked = (if (clip.isPhoto) photo(segment, clip) else video(segment, clip)) ?: continue
            val repeat = if (clip.isPhoto) !photosUsed.add(clip.number) else kept.any { it.clip == clip.number && overlapsByHalf(it, checked) }
            if (repeat) continue
            kept += checked.copy(transition = if (kept.isEmpty()) null else segment.transition?.let { TRANSITIONS[idKey(it)] })
        }
        if (kept.isEmpty()) return null
        val used = kept.mapTo(mutableSetOf()) { it.clip }
        return CheckedEdit(
            summary = cleanText(answer.summary, SUMMARY_MAX).orEmpty(),
            style = choices.style ?: answer.style?.let { STYLES[idKey(it)] } ?: AutoEditStyle.CINEMATIC,
            aspect = choices.aspect ?: answer.aspect?.let { ASPECTS[idKey(it)] },
            look = answer.look?.let { LOOKS[idKey(it)] },
            music = answer.music?.let { TRACKS[idKey(it)] },
            title = cleanText(answer.title, TEXT_MAX),
            segments = kept,
            unusedClips = clips.count { it.item.analysis != null && it.number !in used },
        )
    }

    /**
     * [text] trimmed, line breaks and tabs made spaces, other control characters removed, runs of
     * spaces made one, then cut at the last word boundary within [max] (a hard cut, never inside a
     * surrogate pair, when one word is longer); null when nothing is left.
     */
    fun cleanText(text: String?, max: Int): String? {
        if (text == null) return null
        val spaced = buildString(text.length) {
            for (char in text) {
                when {
                    char.isWhitespace() -> append(' ')
                    char.isISOControl() -> Unit
                    else -> append(char)
                }
            }
        }
        val tidy = spaced.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        if (tidy.length <= max) return tidy.ifEmpty { null }
        val space = tidy.lastIndexOf(' ', max)
        val cut = if (space > 0) tidy.substring(0, space) else tidy.substring(0, if (tidy[max - 1].isHighSurrogate()) max - 1 else max)
        return cut.trimEnd().ifEmpty { null }
    }

    /** Rule 2 (P8): no end drops it, no start is 0; both clamped into the clip; at least [MIN_SEGMENT_US] left. */
    private fun video(segment: AnswerSegment, clip: EditClip): CheckedSegment? {
        val endS = segment.endS?.takeIf(Double::isFinite) ?: return null
        val startS = segment.startS?.takeIf(Double::isFinite) ?: 0.0
        val startUs = micros(startS).coerceIn(0, clip.lengthUs)
        val endUs = micros(endS).coerceIn(0, clip.lengthUs)
        if (endUs - startUs < MIN_SEGMENT_US) return null
        return CheckedSegment(
            clip = clip.number,
            startUs = startUs,
            endUs = endUs,
            speed = speed(segment.speed, clip, endUs - startUs),
            transition = null,
            sound = segment.sound == true && clip.item.asset.hasAudio,
            text = cleanText(segment.text, TEXT_MAX),
            focusX = focus(segment.focusX),
            focusY = focus(segment.focusY),
            effect = effect(segment.effect, forPhoto = false),
            motion = null,
        )
    }

    /** Rule 3: 0.8 to 6 s on screen, 2.5 s when missing; start, end and speed are ignored. */
    private fun photo(segment: AnswerSegment, clip: EditClip): CheckedSegment {
        val shownUs = segment.seconds?.takeIf(Double::isFinite)?.let { micros(it).coerceIn(PHOTO_MIN_US, PHOTO_MAX_US) } ?: PHOTO_DEFAULT_US
        return CheckedSegment(
            clip = clip.number,
            startUs = 0,
            endUs = shownUs,
            speed = 1f,
            transition = null,
            sound = false,
            text = cleanText(segment.text, TEXT_MAX),
            focusX = focus(segment.focusX),
            focusY = focus(segment.focusY),
            effect = effect(segment.effect, forPhoto = true),
            motion = when (segment.motion?.let(::idKey)) {
                "zoomin" -> PhotoMotion.ZOOM_IN
                "zoomout" -> PhotoMotion.ZOOM_OUT
                else -> null
            },
        )
    }

    /**
     * Rule 4: the nearest allowed speed, 1 when it can't be read; 0.5 only at [HALF_SPEED_FPS] or
     * more, else 0.75 (an unknown rate counts as under, P15); and the fastest speed below the asked
     * one that keeps the played length at least [MIN_SEGMENT_US].
     */
    private fun speed(text: String?, clip: EditClip, rangeUs: Long): Float {
        val fps = clip.item.analysis?.frameRate ?: clip.item.asset.frameRate
        val halfAllowed = fps != null && fps >= HALF_SPEED_FPS
        val allowed = SPEEDS.filter { it != HALF_SPEED || halfAllowed }
        val asked = text?.let(Lenient::number)
        var speed = asked?.let { value -> SPEEDS.minBy { abs(it - value) } } ?: 1f
        if (speed == HALF_SPEED && !halfAllowed) speed = GENTLE_SLOW
        if (played(rangeUs, speed) < MIN_SEGMENT_US) {
            speed = allowed.filter { it < speed }.sortedDescending().firstOrNull { played(rangeUs, it) >= MIN_SEGMENT_US } ?: 1f
        }
        return speed
    }

    /** Rule 5 (P7): an overlap of more than half the shorter of the two. */
    private fun overlapsByHalf(a: CheckedSegment, b: CheckedSegment): Boolean {
        val overlap = min(a.endUs, b.endUs) - max(a.startUs, b.startUs)
        val shorter = min(a.endUs - a.startUs, b.endUs - b.startUs)
        return overlap * 2 > shorter
    }

    /** Rule 9: an unknown effect, or "none", is none, and so is one a photo can't take. */
    private fun effect(text: String?, forPhoto: Boolean): EffectKind? =
        text?.let { EFFECTS[idKey(it)] }?.takeIf { !forPhoto || it.forPhotos }

    /** Rule 10: clamped to 0–1, the centre when missing. */
    private fun focus(value: Double?): Float = value?.takeIf(Double::isFinite)?.coerceIn(0.0, 1.0)?.toFloat() ?: 0.5f

    private fun played(rangeUs: Long, speed: Float): Long = (rangeUs / speed.toDouble()).roundToLong()

    private fun micros(seconds: Double): Long = (seconds * 1_000_000).roundToLong()
}
