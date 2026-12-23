package com.frameflow.studio.core.media.edit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ReverseSoundTest {
    private fun shorts(vararg values: Int) = ShortArray(values.size) { values[it].toShort() }

    @Test
    fun monoAndStereoKeepTheirChannels() {
        assertEquals(1, ReverseSound.channelsOut(1))
        assertEquals(2, ReverseSound.channelsOut(2))
        assertEquals(2, ReverseSound.channelsOut(6))
    }

    @Test
    fun framesComeLastFirstWithTheirChannelsInOrder() {
        val stereo = ReverseSound.Pcm(channels = 2).apply { append(shorts(1, 10, 2, 20, 3, 30), count = 6, channels = 2) }

        assertArrayEquals(shorts(3, 30, 2, 20, 1, 10), stereo.reversed(frames = 3))
    }

    @Test
    fun soundMissingAtTheEndOfTheSourceIsSilenceAtTheStart() {
        val mono = ReverseSound.Pcm(channels = 1).apply { append(shorts(1, 2), count = 2, channels = 1) }

        assertArrayEquals(shorts(0, 0, 2, 1), mono.reversed(frames = 4))
    }

    @Test
    fun soundPastTheWantedLengthIsLeftOut() {
        val mono = ReverseSound.Pcm(channels = 1).apply { append(shorts(1, 2, 3, 4), count = 4, channels = 1) }

        assertArrayEquals(shorts(3, 2, 1), mono.reversed(frames = 3))
    }

    @Test
    fun moreThanTwoChannelsAreMixedToStereoWithoutGettingLouder() {
        val pcm = ReverseSound.Pcm(channels = 2)
        // Six equal channels stay at their level; a sound only on the first stays left.
        pcm.append(shorts(3000, 3000, 3000, 3000, 3000, 3000, 3000, 0, 0, 0, 0, 0), count = 12, channels = 6)

        assertEquals(2, pcm.frames)
        assertArrayEquals(shorts(1000, 0, 3000, 3000), pcm.reversed(frames = 2))
    }

    @Test
    fun loudSurroundSoundDoesNotWrapAround() {
        val pcm = ReverseSound.Pcm(channels = 2)
        pcm.append(ShortArray(6) { Short.MAX_VALUE }, count = 6, channels = 6)

        assertArrayEquals(shorts(Short.MAX_VALUE.toInt(), Short.MAX_VALUE.toInt()), pcm.reversed(frames = 1))
    }

    @Test
    fun appendsGrowPastTheirFirstRoom() {
        val pcm = ReverseSound.Pcm(channels = 1)
        repeat(1000) { pcm.append(shorts(it), count = 1, channels = 1) }

        val reversed = pcm.reversed(frames = 1000)
        assertEquals(999, reversed.first().toInt())
        assertEquals(0, reversed.last().toInt())
    }

    @Test
    fun framesForASpanFollowTheRate() {
        assertEquals(88_200, ReverseSound.framesIn(0, 2_000_000, 44_100))
        assertEquals(48_000, ReverseSound.framesIn(500_000, 1_500_000, 48_000))
    }

    @Test
    fun bitrateFitsLowSampleRates() {
        assertEquals(192_000, ReverseSound.bitrate(sampleRate = 48_000, channels = 2))
        assertEquals(64_000, ReverseSound.bitrate(sampleRate = 16_000, channels = 1))
    }
}
