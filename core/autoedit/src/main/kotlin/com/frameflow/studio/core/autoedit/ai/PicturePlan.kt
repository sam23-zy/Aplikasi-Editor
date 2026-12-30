package com.frameflow.studio.core.autoedit.ai

import kotlin.math.max

/** Which pictures of the clips the AI sees, and when in each video they are taken. */
object PicturePlan {
    /** The most pictures Gemini is sent. */
    const val CAP = 240

    /** The pictures Gemini Nano describes, unless there are more items than this. */
    const val NANO_CAP = 40

    private const val MIN_SPACING_US = 1_000_000L

    private val ORDER = compareBy<MediaKey>({ it.clip }, { it.atUs ?: -1 })

    /**
     * The pictures Gemini sees, in clip order, then time order: one for each photo, and the
     * videos' pictures from [candidates]. Over [CAP], every photo and each video's earliest
     * picture are kept and the rest are thinned evenly.
     */
    fun forGemini(clips: List<EditClip>): List<MediaKey> {
        val candidates = candidates(clips)
        if (candidates.size <= CAP) return candidates
        val firstTaken = mutableSetOf<Int>()
        val kept = mutableListOf<MediaKey>()
        val rest = mutableListOf<MediaKey>()
        for (key in candidates) if (key.atUs == null || firstTaken.add(key.clip)) kept += key else rest += key
        val places = (CAP - kept.size).coerceAtLeast(0)
        val chosen = List(places) { i -> rest[(i.toLong() * rest.size / places).toInt()] }
        return (kept + chosen).sortedWith(ORDER)
    }

    /**
     * Every picture before thinning. Spacing is the larger of 1 s and the total video length over
     * the places left after the photos. Each video has pictures at spacing/2 + k × spacing before
     * its end (one at its middle when none fits), and one at each shot change unless a picture
     * already lies in [change, change + spacing/2).
     */
    internal fun candidates(clips: List<EditClip>): List<MediaKey> {
        val photos = clips.count { it.isPhoto }
        val totalUs = clips.filterNot { it.isPhoto }.sumOf { it.lengthUs }
        val spacing = max(MIN_SPACING_US, totalUs / (CAP - photos).coerceAtLeast(1))
        return clips.flatMap { clip ->
            if (clip.isPhoto) listOf(MediaKey(clip.number, null)) else videoTimes(clip, spacing).map { MediaKey(clip.number, it) }
        }
    }

    private fun videoTimes(clip: EditClip, spacing: Long): List<Long> {
        val lengthUs = clip.lengthUs
        val half = spacing / 2
        val times = generateSequence(half) { it + spacing }.takeWhile { it < lengthUs }.toMutableList()
        if (times.isEmpty()) times += lengthUs / 2
        clip.item.analysis?.boundariesUs.orEmpty().filter { it in 0 until lengthUs }.sorted().forEach { change ->
            if (times.none { it >= change && it < change + half }) times += change
        }
        return times.distinct().sorted()
    }

    /**
     * The pictures Gemini Nano sees: max([NANO_CAP], item count) in all. Every item gets one
     * first (a video's at its middle); the places left go to the videos in proportion to their
     * length, the largest remainders first. A video with n pictures has them at
     * length × (k + 0.5) / n.
     */
    fun forNano(clips: List<EditClip>): List<MediaKey> {
        val counts = IntArray(clips.size) { 1 }
        val left = max(NANO_CAP, clips.size) - clips.size
        val videos = clips.indices.filter { !clips[it].isPhoto && clips[it].lengthUs > 0 }
        val totalUs = videos.sumOf { clips[it].lengthUs }
        if (left > 0 && totalUs > 0) {
            val shares = videos.associateWith { left.toDouble() * clips[it].lengthUs / totalUs }
            shares.forEach { (index, share) -> counts[index] += share.toInt() }
            val given = shares.values.sumOf { it.toInt() }
            videos.sortedWith(compareByDescending<Int> { shares.getValue(it) - shares.getValue(it).toInt() }.thenBy { it })
                .take(left - given)
                .forEach { counts[it]++ }
        }
        return clips.flatMapIndexed { index, clip ->
            if (clip.isPhoto) {
                listOf(MediaKey(clip.number, null))
            } else {
                val n = counts[index]
                List(n) { k -> MediaKey(clip.number, clip.lengthUs * (2 * k + 1) / (2 * n)) }
            }
        }
    }
}
