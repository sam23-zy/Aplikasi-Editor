package com.frameflow.studio.core.media.edit

/** One decode pass: seek to [seekUs] (a sync frame), decode, and keep the frames from [keepFromUs] to [keepToUs], inclusive. */
data class ReversePass(val seekUs: Long, val keepFromUs: Long, val keepToUs: Long)

/**
 * How Reverse reads a video backwards with a decoder that only goes forwards: a group of pictures
 * at a time, from the last group to the first, holding at most a budget of decoded frames.
 */
object ReversePlan {
    const val BUDGET_BYTES = 128L * 1024 * 1024
    private const val MIN_FRAMES = 2
    private const val MAX_FRAMES = 64

    /** Frames held at once for RGBA frames of [width]×[height] within [budgetBytes], in 2..64. */
    fun maxFrames(width: Int, height: Int, budgetBytes: Long = BUDGET_BYTES): Int {
        val frameBytes = 4L * width.coerceAtLeast(1) * height.coerceAtLeast(1)
        return (budgetBytes / frameBytes).coerceIn(MIN_FRAMES.toLong(), MAX_FRAMES.toLong()).toInt()
    }

    /**
     * Passes that give every frame in [frameTimesUs] once, last first. The times are presentation
     * times, in any order.
     * - A group of pictures is the frames from one sync time to the next. Frames before every sync
     *   (a file that does not start with one) are a group of their own, read from the first of them.
     * - Groups go last first. A group of more than [maxFrames] frames is cut into runs of at most
     *   [maxFrames], its last run first.
     * - Each pass seeks to its group's sync time, the last at or before its first frame, and
     *   keeps the frames from keepFromUs to keepToUs inclusive. No pass keeps frames of two groups.
     */
    fun passes(frameTimesUs: LongArray, syncTimesUs: LongArray, maxFrames: Int): List<ReversePass> {
        require(maxFrames >= 1) { "maxFrames must be positive" }
        val frames = frameTimesUs.distinct().sorted()
        if (frames.isEmpty()) return emptyList()
        val given = syncTimesUs.distinct().sorted()
        val syncs = if (given.isEmpty() || frames.first() < given.first()) listOf(frames.first()) + given else given
        val groups = frames.groupBy { time -> syncs.last { it <= time } }
        return groups.entries.sortedByDescending { it.key }.flatMap { (sync, times) ->
            times.chunked(maxFrames).asReversed().map { run -> ReversePass(sync, run.first(), run.last()) }
        }
    }
}
