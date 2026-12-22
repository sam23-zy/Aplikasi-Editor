package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class TimelineTest {
    @Test
    fun clipDuration_accountsForSpeed() {
        val clip = Clip("c1", "v1", startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = 4_000_000, speed = 2f)

        assertEquals(2_000_000L, clip.durationUs)
        assertEquals(3_000_000L, clip.endUs)
    }

    @Test
    fun durationIsTheMainTracksEnd() {
        val main = Track("main", TrackKind.MAIN, listOf(Clip("c1", "v1", 0, 0, 3_000_000)))
        val audio = Track("a", TrackKind.AUDIO, listOf(Clip("c2", "s1", 2_000_000, 0, 5_000_000)))

        assertEquals(3_000_000L, Timeline(listOf(main, audio)).durationUs)
        assertEquals(0L, Timeline(listOf(audio)).durationUs, "no main track, no project length")
    }

    @Test
    fun emptyTimeline_hasNoMainTrackAndZeroDuration() {
        val timeline = Timeline()

        assertNull(timeline.mainTrack)
        assertEquals(0L, timeline.durationUs)
    }

    @Test
    fun packed_laysClipsBackToBackFromZero() {
        val track = Track(
            "main",
            TrackKind.MAIN,
            listOf(Clip("c1", "v1", 9_000_000, 0, 1_000_000), Clip("c2", "v2", 500, 1_000_000, 3_000_000)),
        ).packed()

        assertEquals(listOf(0L, 1_000_000L), track.clips.map { it.startUs })
    }

    private val dissolve = Transition(TransitionKind.DISSOLVE, 1_000_000)

    private fun clip(id: String, lengthUs: Long, transition: Transition? = null) =
        Clip(id, "v1", startUs = 0, sourceStartUs = 0, sourceEndUs = lengthUs, transitionIn = transition)

    private fun main(vararg clips: Clip) = Track("main", TrackKind.MAIN, clips.toList()).packed()

    @Test
    fun packed_overlapsEachClipByItsTransition() {
        val track = main(clip("c1", 3_000_000), clip("c2", 3_000_000, dissolve), clip("c3", 3_000_000))

        assertEquals(listOf(0L, 2_000_000L, 5_000_000L), track.clips.map { it.startUs })
        assertEquals(8_000_000L, Timeline(listOf(track)).durationUs)
        assertEquals(dissolve, track.clips[1].transitionIn)
    }

    @Test
    fun packed_clampsTransitionsToHalfTheShorterNeighbour() {
        val track = main(clip("c1", 2_000_000), clip("c2", 600_000, dissolve))

        assertEquals(300_000L, track.clips[1].transitionIn?.durationUs)
        assertEquals(1_700_000L, track.clips[1].startUs)
        assertEquals(300_000L, track.transitionLimitUs(1))
        assertEquals(0L, track.transitionLimitUs(0), "the first clip has no transition")
        assertEquals(0L, track.transitionLimitUs(2), "out of range")
    }

    @Test
    fun packed_capsTransitionsAtTwoSeconds() {
        val track = main(clip("c1", 10_000_000), clip("c2", 10_000_000, Transition(TransitionKind.DISSOLVE, Transition.MAX_US)))

        assertEquals(Transition.MAX_US, track.transitionLimitUs(1))
        assertEquals(Transition.MAX_US, track.clips[1].transitionIn?.durationUs)
    }

    @Test
    fun packed_dropsTheFirstClipsTransitionAndOnesThatCannotFit() {
        val half = Transition(TransitionKind.WIPE_LEFT, 500_000)

        val track = main(clip("c1", 3_000_000, half), clip("c2", 150_000, half), clip("c3", 3_000_000, half))

        assertEquals(listOf(null, null, null), track.clips.map { it.transitionIn })
        assertEquals(listOf(0L, 3_000_000L, 3_150_000L), track.clips.map { it.startUs })
    }

    @Test
    fun packed_ofAPackedTrackIsTheSame() {
        val track = main(clip("c1", 3_000_000), clip("c2", 3_000_000, dissolve))

        assertEquals(track, track.packed())
    }

    @Test
    fun ownPartExcludesBothOverlaps() {
        val track = main(
            clip("c1", 3_000_000),
            clip("c2", 3_000_000, dissolve),
            clip("c3", 3_000_000, Transition(TransitionKind.DISSOLVE, 500_000)),
        )

        assertEquals(0L until 2_000_000L, track.ownPart(0))
        assertEquals(3_000_000L until 4_500_000L, track.ownPart(1))
        assertEquals(5_000_000L until 7_500_000L, track.ownPart(2))
    }

    @Test
    fun mainClipAtSkipsTransitionOverlaps() {
        val timeline = Timeline(listOf(main(clip("c1", 3_000_000), clip("c2", 3_000_000, dissolve))))

        assertEquals("c1", timeline.mainClipAt(1_000_000)?.id)
        assertNull(timeline.mainClipAt(2_500_000), "inside the dissolve")
        assertEquals("c2", timeline.mainClipAt(3_000_000)?.id)
        assertNull(timeline.mainClipAt(5_000_000), "past the end")
    }

    @Test
    fun textsAndTrackOfFindItemsOnEveryKindOfTrack() {
        val title = TextClip("t1", 0, 2_000_000, "Hello")
        val cue = TextClip("t2", 0, 1_000_000, "Hi")
        val text = Track("text", TrackKind.TEXT, texts = listOf(title))
        val captions = Track("cc", TrackKind.CAPTIONS, texts = listOf(cue), captionStyle = CaptionStyle())
        val audio = Track("a", TrackKind.AUDIO, listOf(Clip("s", "song", 1_000_000, 0, 9_000_000)))
        val timeline = Timeline(listOf(main(clip("c1", 3_000_000)), text, captions, audio))

        assertEquals(listOf(title, cue), timeline.texts)
        assertSame(captions, timeline.captionTrack)
        assertSame(text, timeline.trackOf("t1"))
        assertSame(audio, timeline.trackOf("s"))
        assertEquals(TrackKind.MAIN, timeline.trackOf("c1")?.kind)
        assertNull(timeline.trackOf("nothing"))
        assertEquals(10_000_000L, audio.endUs)
        assertEquals(2_000_000L, text.endUs, "a text track ends with its last text")
    }

    @Test
    fun clipCountCountsTheMainTrack() {
        val audio = Track("a", TrackKind.AUDIO, listOf(Clip("s", "song", 0, 0, 9_000_000)))
        val document = emptyDocument().copy(timeline = Timeline(listOf(main(clip("c1", 3_000_000), clip("c2", 1_000_000)), audio)))

        assertEquals(2, document.clipCount)
    }
}
