package com.frameflow.studio.core.media.audio

/** Which sample frames of a decoded block fall in a time range. */
internal object PcmRange {
    private const val US_PER_SECOND = 1_000_000L

    /**
     * The frames of a block of [frames] sample frames starting at [startUs] that fall in
     * [fromUs, toUs): frame i is at `startUs + i / sampleRate` seconds.
     */
    fun kept(startUs: Long, frames: Int, sampleRate: Int, fromUs: Long, toUs: Long): IntRange {
        val first = framesBefore(fromUs - startUs, sampleRate, frames)
        val end = if (toUs == Long.MAX_VALUE) frames else framesBefore(toUs - startUs, sampleRate, frames)
        return first until maxOf(first, end)
    }

    /** The number of frames, of [frames], that start before [us] after the block's start. */
    private fun framesBefore(us: Long, sampleRate: Int, frames: Int): Int {
        if (us <= 0) return 0
        if (us >= (Long.MAX_VALUE - US_PER_SECOND) / sampleRate) return frames
        return minOf((us * sampleRate + US_PER_SECOND - 1) / US_PER_SECOND, frames.toLong()).toInt()
    }
}
