package com.frameflow.studio.core.autoedit.ai

/** Which clips' sound Gemini hears. */
object SoundPlan {
    /** At most 30 minutes of sound in all. */
    const val MAX_US = 30 * 60 * 1_000_000L

    /**
     * The numbers of the videos with sound whose sound is sent: in pick order while the total
     * fits [MAX_US]. A clip that doesn't fit is skipped, and later ones that still fit are sent.
     */
    fun forGemini(clips: List<EditClip>): Set<Int> {
        var totalUs = 0L
        val sent = linkedSetOf<Int>()
        for (clip in clips) {
            if (clip.isPhoto || !clip.item.asset.hasAudio) continue
            if (totalUs + clip.lengthUs <= MAX_US) {
                totalUs += clip.lengthUs
                sent += clip.number
            }
        }
        return sent
    }
}
