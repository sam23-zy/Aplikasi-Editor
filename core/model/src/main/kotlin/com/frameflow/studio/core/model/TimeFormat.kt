package com.frameflow.studio.core.model

import java.util.Locale
import kotlin.math.roundToLong

object TimeFormat {
    /** `m:ss`, or `h:mm:ss` from one hour. */
    fun duration(us: Long): String {
        val totalSeconds = us.coerceAtLeast(0) / 1_000_000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
        }
    }

    /** `mm:ss:ff` (frames), or `h:mm:ss:ff` from one hour. */
    fun timecode(us: Long, fps: Int): String {
        val safeFps = fps.coerceAtLeast(1)
        val frames = frameIndex(us, safeFps)
        val totalSeconds = frames / safeFps
        val frame = frames % safeFps
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d:%02d", hours, minutes, seconds, frame)
        } else {
            String.format(Locale.ROOT, "%02d:%02d:%02d", minutes, seconds, frame)
        }
    }

    /**
     * The frame [us] falls in at [fps]. Frame start times are rounded to whole microseconds, so
     * a time up to half a microsecond before a frame's exact start still counts as that frame.
     */
    fun frameIndex(us: Long, fps: Int): Long = (2 * us.coerceAtLeast(0) + 1) * fps / 2_000_000

    /** When frame [frame] starts at [fps], to the nearest microsecond. */
    fun frameStartUs(frame: Long, fps: Int): Long = (frame.coerceAtLeast(0) * 1_000_000.0 / fps).roundToLong()

    /**
     * Reads a time a person typed: `mm:ss:ff`, `h:mm:ss:ff`, `m:ss`, or seconds such as `12.5`
     * (a comma works too). The result is on a frame boundary at [fps]; null when the text is not a
     * time, including frames of [fps] or more and seconds or minutes past 59.
     */
    fun parse(text: String, fps: Int): Long? {
        if (fps <= 0) return null
        val trimmed = text.trim()
        val frames = when {
            SECONDS.matches(trimmed) -> (trimmed.replace(',', '.').toDouble() * fps).roundToLong()
            CLOCK.matches(trimmed) -> clockFrames(trimmed.split(':').map(String::toLong), fps) ?: return null
            else -> return null
        }
        return frameStartUs(frames, fps)
    }

    private fun clockFrames(parts: List<Long>, fps: Int): Long? = when (parts.size) {
        2 -> {
            val (minutes, seconds) = parts
            if (seconds >= 60) null else (minutes * 60 + seconds) * fps
        }
        3 -> {
            val (minutes, seconds, frames) = parts
            if (seconds >= 60 || frames >= fps) null else (minutes * 60 + seconds) * fps + frames
        }
        4 -> {
            val (hours, minutes, seconds, frames) = parts
            if (minutes >= 60 || seconds >= 60 || frames >= fps) null else ((hours * 60 + minutes) * 60 + seconds) * fps + frames
        }
        else -> null
    }

    private val SECONDS = Regex("""\d{1,7}([.,]\d{1,6})?""")
    private val CLOCK = Regex("""\d{1,5}(:\d{1,5}){1,3}""")
}
