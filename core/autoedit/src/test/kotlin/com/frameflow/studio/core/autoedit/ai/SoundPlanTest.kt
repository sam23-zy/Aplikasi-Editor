package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.video
import kotlin.test.Test
import kotlin.test.assertEquals

class SoundPlanTest {
    @Test
    fun soundFitsThirtyMinutesSkippingWhatDoesNot() {
        val clips = EditClips.of(listOf(video(durationUs = 1_200.s), video(durationUs = 900.s), video(durationUs = 300.s)))

        assertEquals(setOf(1, 3), SoundPlan.forGemini(clips))
    }

    @Test
    fun silentVideosAndPhotosSendNoSound() {
        val silent = video(durationUs = 10.s).let { it.copy(asset = it.asset.copy(hasAudio = false)) }

        assertEquals(emptySet(), SoundPlan.forGemini(EditClips.of(listOf(silent, photo()))))
    }
}
