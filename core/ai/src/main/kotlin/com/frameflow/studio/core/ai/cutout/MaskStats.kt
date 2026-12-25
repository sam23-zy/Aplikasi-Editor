package com.frameflow.studio.core.ai.cutout

/** Whether a confidence mask holds a subject at all. */
object MaskStats {
    /** A pixel at least this sure is the subject's. */
    const val THRESHOLD = 0.5f

    /** A subject covers at least this share of the picture. */
    const val MIN_SHARE = 0.005f

    fun subjectFound(confidence: FloatArray): Boolean {
        if (confidence.isEmpty()) return false
        return confidence.count { it >= THRESHOLD } >= MIN_SHARE * confidence.size
    }
}
