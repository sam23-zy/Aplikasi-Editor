package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PicturePlanTest {
    private fun clips(vararg items: PlanItem) = EditClips.of(items.toList())

    /** The times of [clip]'s pictures, in order. */
    private fun List<MediaKey>.of(clip: Int) = filter { it.clip == clip }.map { it.atUs }

    @Test
    fun spacingFollowsTheTotalLength() {
        val keys = PicturePlan.forGemini(clips(video(durationUs = 60.s)))

        assertEquals((0 until 60).map { 500_000L + it * 1_000_000L }, keys.of(1))
    }

    @Test
    fun twoLongVideosShareTheCap() {
        val keys = PicturePlan.forGemini(clips(video(durationUs = 1_200.s), video(durationUs = 1_200.s)))

        assertEquals(240, keys.size)
        for (clip in 1..2) {
            val times = keys.of(clip)
            assertEquals(120, times.size)
            assertEquals(5.s, times.first())
            assertEquals(1_195.s, times.last())
        }
    }

    @Test
    fun photosTakeTheirPlacesFirst() {
        val keys = PicturePlan.forGemini(EditClips.of(List(40) { photo() } + video(durationUs = 1_000.s)))

        assertEquals((1..40).map { MediaKey(it, null) }, keys.filter { it.atUs == null })
        assertEquals((0 until 200).map { 2_500_000L + it * 5_000_000L }, keys.of(41))
    }

    @Test
    fun shotChangeAddsAPictureUnlessOneFollowsClosely() {
        val times = PicturePlan.forGemini(clips(video(durationUs = 100.s, boundariesUs = listOf(4.s, 6.2.s)))).of(1)

        assertTrue(4.s in times, "no picture in [4.0 s, 4.5 s), so one is added at the change")
        assertFalse(6.2.s in times, "6.5 s follows within half a spacing")
        assertEquals(101, times.size)
    }

    @Test
    fun aShortVideoGetsOnePictureInItsMiddle() {
        val keys = PicturePlan.forGemini(clips(video(durationUs = 2_400.s), video(durationUs = 3.s)))

        assertEquals(listOf(1.5.s), keys.of(2))
    }

    @Test
    fun overTheCapKeepsPhotosAndFirstPicturesAndThinsEvenly() {
        val clips = clips(photo(), video(durationUs = 240.s, boundariesUs = (1..20).map { (it * 10).s }))
        val candidates = PicturePlan.candidates(clips)
        assertTrue(candidates.size > PicturePlan.CAP, "the shot changes take it over the cap")

        val keys = PicturePlan.forGemini(clips)

        assertEquals(240, keys.size)
        assertTrue(MediaKey(1, null) in keys, "the photo is kept")
        assertTrue(candidates.first { it.clip == 2 } in keys, "the video's earliest picture is kept")
        assertTrue(candidates.containsAll(keys), "nothing is made up")
        val dropped = candidates.indices.filter { candidates[it] !in keys }
        assertTrue(dropped.zipWithNext().none { (a, b) -> b == a + 1 }, "dropped evenly: never two in a row")
        assertEquals(keys.sortedWith(compareBy({ it.clip }, { it.atUs })), keys, "in clip-then-time order")
    }

    @Test
    fun nanoSharesItsPlacesByVideoLength() {
        val keys = PicturePlan.forNano(clips(video(durationUs = 10.s), video(durationUs = 30.s), photo()))

        assertEquals(listOf(10, 29, 1), (1..3).map { clip -> keys.count { it.clip == clip } })
        assertEquals((0 until 10).map { 500_000L + it * 1_000_000L }, keys.of(1))
        assertEquals(listOf<Long?>(null), keys.of(3))
    }

    @Test
    fun nanoSeesEveryItemWhenThereAreMany() {
        val keys = PicturePlan.forNano(EditClips.of(List(45) { photo() }))

        assertEquals((1..45).map { MediaKey(it, null) }, keys)
    }
}
