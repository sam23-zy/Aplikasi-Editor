package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.model.ReverseSource
import com.frameflow.studio.core.model.TrackKind
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class SpeechItemsTest {
    @Test
    fun videoSoundIsListenedTo() {
        val document = talk(
            listOf(talkingVideo("v1"), talkingVideo("v2", hasAudio = false), talkingVideo("v3")),
            track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 10_000_000), clip("c2", "v2", 10_000_000, sourceEndUs = 5_000_000)),
            track("over", TrackKind.OVERLAY, clip("o1", "v3", 2_000_000, sourceStartUs = 1_000_000, sourceEndUs = 4_000_000, speed = 1.5f)),
        )

        val items = SpeechItems.of(document)

        assertEquals(listOf("c1", "o1"), items.map { it.clipId })
        assertEquals(SpeechItem("o1", "v3", 1_000_000, 4_000_000, 2_000_000, 1.5f), items[1])
        assertEquals(4_000_000L, items[1].timelineEndUs)
    }

    @Test
    fun silencedOrReversedClipsAreSkipped() {
        val reversed = clip("c2", "v1", 4_000_000, sourceEndUs = 4_000_000).copy(reversedFrom = ReverseSource("v1", 0, 4_000_000))
        val document = talk(
            listOf(talkingVideo("v1"), sound("r1", "ff-project:rec-a1.m4a")),
            track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 4_000_000, volume = 0f), reversed),
            track("over", TrackKind.OVERLAY, clip("o1", "v1", 0, sourceEndUs = 2_000_000), hidden = true),
            track("a1", TrackKind.AUDIO, clip("s1", "r1", 0, sourceEndUs = 2_000_000), muted = true),
        )
        val mutedMain = talk(listOf(talkingVideo("v1")), track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 4_000_000), muted = true))

        assertTrue(SpeechItems.of(document).isEmpty())
        assertTrue(SpeechItems.of(mutedMain).isEmpty())
    }

    @Test
    fun recordingsAndVoiceoversAreListenedTo() {
        val document = talk(
            listOf(talkingVideo("v1", hasAudio = false), sound("r1", "ff-project:rec-a1.m4a"), sound("t1", "ff-project:voiceover-b2.wav")),
            track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 20_000_000)),
            track("a1", TrackKind.AUDIO, clip("s2", "t1", 6_000_000, sourceEndUs = 3_000_000), clip("s1", "r1", 1_000_000, sourceEndUs = 2_000_000)),
        )

        assertEquals(listOf("s1", "s2"), SpeechItems.of(document).map { it.clipId })
    }

    @Test
    fun extractedVideoSoundIsListenedTo() {
        val document = talk(
            listOf(talkingVideo("v1")),
            track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 8_000_000, volume = 0f)),
            track("a1", TrackKind.AUDIO, clip("s1", "v1", 0, sourceEndUs = 8_000_000)),
        )

        assertEquals(listOf("s1"), SpeechItems.of(document).map { it.clipId })
    }

    @Test
    fun musicAndSoundsAreNotListenedTo() {
        val document = talk(
            listOf(
                talkingVideo("v1", hasAudio = false),
                sound("m1", "ff-music:abc"),
                sound("e1", "ff-sound:whoosh"),
                sound("d1", "content://media/external/audio/media/9"),
                sound("x1", "ff-project:music-c3.m4a"),
            ),
            track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 20_000_000)),
            track("a1", TrackKind.AUDIO, clip("s1", "m1", 0, sourceEndUs = 2_000_000), clip("s2", "e1", 3_000_000, sourceEndUs = 1_000_000)),
            track("a2", TrackKind.AUDIO, clip("s3", "d1", 0, sourceEndUs = 2_000_000), clip("s4", "x1", 5_000_000, sourceEndUs = 2_000_000)),
        )

        assertTrue(SpeechItems.of(document).isEmpty())
    }

    @Test
    fun soundPastTheEndIsNotListenedTo() {
        val document = talk(
            listOf(talkingVideo("v1"), sound("r1", "ff-project:rec-a1.m4a")),
            track("main", TrackKind.MAIN, clip("c1", "v1", 0, sourceEndUs = 10_000_000, volume = 0f)),
            track("over", TrackKind.OVERLAY, clip("o1", "v1", 8_000_000, sourceStartUs = 1_000_000, sourceEndUs = 9_000_000, speed = 2f)),
            track("a1", TrackKind.AUDIO, clip("s1", "r1", 10_000_000, sourceEndUs = 2_000_000)),
        )

        val items = SpeechItems.of(document)

        assertEquals(listOf(SpeechItem("o1", "v1", 1_000_000, 5_000_000, 8_000_000, 2f)), items, "only the 2 s before the end is played")
    }

    @Test
    fun totalCountsSourceLengths() {
        val items = listOf(
            SpeechItem("c1", "v1", 0, 10_000_000, 0, 2f),
            SpeechItem("c2", "v1", 2_000_000, 5_000_000, 5_000_000, 1f),
        )

        assertEquals(13_000_000L, SpeechItems.totalUs(items))
        assertEquals(3_600_000_000L, SpeechItems.MAX_TOTAL_US)
    }
}
