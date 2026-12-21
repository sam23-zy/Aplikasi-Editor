package com.frameflow.studio.core.model

import java.util.Locale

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
        val safeUs = us.coerceAtLeast(0)
        val totalSeconds = safeUs / 1_000_000
        val frame = (safeUs % 1_000_000) * fps / 1_000_000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d:%02d", hours, minutes, seconds, frame)
        } else {
            String.format(Locale.ROOT, "%02d:%02d:%02d", minutes, seconds, frame)
        }
    }
}
