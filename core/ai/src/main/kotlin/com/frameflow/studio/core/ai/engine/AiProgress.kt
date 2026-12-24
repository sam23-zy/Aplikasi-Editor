package com.frameflow.studio.core.ai.engine

/** How far an AI job has got. */
sealed interface AiProgress {
    /** A model is being downloaded; [fraction] is of the download. */
    data class Downloading(val fraction: Float) : AiProgress

    /** The work itself: [fraction] of part [part] of [of] (a clip of several, say). */
    data class Working(val fraction: Float, val part: Int = 1, val of: Int = 1) : AiProgress
}

/**
 * The share of the work done, 0..1. A download counts as none of it: its own percentage is shown
 * while it runs.
 */
fun AiProgress.overall(): Float = when (this) {
    is AiProgress.Downloading -> 0f
    is AiProgress.Working -> {
        val share = ((part - 1) + fraction) / of
        if (share.isNaN() || of <= 0) 0f else share.coerceIn(0f, 1f)
    }
}

/** Why an AI job did not finish. */
enum class AiFailure {
    /** The engine cannot run on this phone. */
    ENGINE_UNAVAILABLE,

    /** The model could not be downloaded. */
    DOWNLOAD_FAILED,

    /** The picture or sound could not be read. */
    UNREADABLE,

    /** There is no room to save the result. */
    NO_SPACE,

    /** The engine ran but failed. */
    ENGINE_FAILED,
}
