package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.OwnedMedia
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundSynthTest {
    private val rendered = Sound.entries.associateWith(SoundSynth::render)

    @Test
    fun eighteenSounds() {
        assertEquals(18, Sound.entries.size)
        assertEquals(18, Sound.entries.map { it.id }.toSet().size)
        // The first twelve keep their places, so their noise keeps its seed.
        assertEquals(
            listOf("whoosh", "swish", "pop", "click", "tap", "ding", "chime", "rise", "drop", "boom", "shutter", "sparkle"),
            Sound.entries.take(12).map { it.id },
        )
        assertEquals(
            listOf(600_000L, 1_200_000L, 1_600_000L, 1_800_000L, 700_000L, 2_500_000L),
            listOf(Sound.GLITCH, Sound.HEARTBEAT, Sound.TYPEWRITER, Sound.BASS_DROP, Sound.NOTIFICATION, Sound.APPLAUSE).map { it.durationUs },
        )
        // Each id makes a built-in sound URI.
        Sound.entries.forEach { OwnedMedia.soundUri(it.id) }
    }

    @Test
    fun everySoundIsLongEnoughToBeAClip() {
        // A shorter sound could not be put on the timeline.
        Sound.entries.forEach { assertTrue(it.name, it.durationUs >= MIN_CLIP_US) }
    }

    @Test
    fun everySoundHasItsLength() {
        rendered.forEach { (sound, pcm) ->
            assertEquals(sound.name, sound.durationUs * SoundSynth.SAMPLE_RATE / 1_000_000, pcm.size.toLong())
        }
    }

    @Test
    fun everySoundPeaksAtMinusOneDb() {
        rendered.forEach { (sound, pcm) ->
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertEquals(sound.name, -1.0, 20 * log10(peak / 32_767.0), 0.05)
        }
    }

    @Test
    fun soundsAreDeterministic() {
        Sound.entries.forEach { assertArrayEquals(it.name, rendered.getValue(it), SoundSynth.render(it)) }
    }

    @Test
    fun edgesAreQuiet() {
        val quiet = 0.01 * 32_767 // −40 dBFS
        val fadeIn = SoundSynth.SAMPLE_RATE / 1_000 // 1 ms
        val fadeOut = SoundSynth.SAMPLE_RATE / 200 // 5 ms
        rendered.forEach { (sound, pcm) ->
            assertTrue("${sound.name} starts at ${pcm.first()}", abs(pcm.first().toInt()) < quiet)
            assertTrue("${sound.name} ends at ${pcm.last()}", abs(pcm.last().toInt()) < quiet)
            // Nothing jumps in or out: the first and last moments stay under the fades' lines.
            for (i in 0 until fadeIn) {
                assertTrue("${sound.name} at sample $i", abs(pcm[i].toInt()) <= 32_767.0 * i / fadeIn + 1)
            }
            for (j in 0 until fadeOut) {
                assertTrue("${sound.name} at ${j + 1} from the end", abs(pcm[pcm.size - 1 - j].toInt()) <= 32_767.0 * j / fadeOut + 1)
            }
        }
    }

    @Test
    fun dingRingsAtItsPitch() {
        val pcm = rendered.getValue(Sound.DING)

        assertTrue(level(pcm, 1_318.5) > 10 * level(pcm, 1_000.0))
    }

    @Test
    fun dropFallsInPitch() {
        val pcm = rendered.getValue(Sound.DROP)
        val tenth = pcm.size / 10

        assertTrue(crossings(pcm, 0, tenth) > 4 * crossings(pcm, 6 * tenth, 7 * tenth))
    }

    @Test
    fun heartbeatThumpsTwiceEachBeat() {
        val energy = energies(rendered.getValue(Sound.HEARTBEAT), SoundSynth.SAMPLE_RATE / 20)
        val loudest = energy.max()
        val peaks = energy.indices.filter { w ->
            energy[w] >= 0.2 * loudest && energy[w] > energy.getOrElse(w - 1) { 0.0 } && energy[w] >= energy.getOrElse(w + 1) { 0.0 }
        }

        assertEquals("peaks in windows $peaks", 4, peaks.size)
    }

    @Test
    fun typewriterClicksAtLeastEightTimes() {
        val pcm = rendered.getValue(Sound.TYPEWRITER)
        val window = SoundSynth.SAMPLE_RATE / 500
        val peaks = (0 until pcm.size / window).map { w -> (w * window until (w + 1) * window).maxOf { abs(pcm[it].toInt()) } }
        val loudest = peaks.max()
        val onsets = peaks.indices.count { w -> peaks[w] > 0.3 * loudest && (1..4).all { k -> w - k < 0 || peaks[w - k] < 0.1 * loudest } }

        assertTrue("$onsets clicks", onsets >= 8)
    }

    @Test
    fun bassDropFallsInPitch() {
        val pcm = rendered.getValue(Sound.BASS_DROP)
        val quarter = pcm.size / 4

        assertTrue(crossings(pcm, 0, quarter) > 2 * crossings(pcm, 3 * quarter, pcm.size))
    }

    @Test
    fun notificationRisesInPitch() {
        val pcm = rendered.getValue(Sound.NOTIFICATION)
        val half = pcm.size / 2

        assertTrue(crossings(pcm, half, pcm.size) > crossings(pcm, 0, half))
    }

    @Test
    fun applauseIsDenseNoise() {
        val pcm = rendered.getValue(Sound.APPLAUSE)
        val window = SoundSynth.SAMPLE_RATE / 4
        val rate = crossings(pcm, 0, pcm.size).toDouble() / pcm.size

        assertTrue("crossing rate $rate", rate > 0.2)
        for (w in 0 until pcm.size / window - 1) {
            val rms = sqrt((w * window until (w + 1) * window).sumOf { pcm[it].toDouble() * pcm[it] } / window)
            assertTrue("window $w is ${20 * log10(rms / 32_767)} dBFS", 20 * log10(rms / 32_767) > -40)
        }
    }

    @Test
    fun glitchIsChopped() {
        val pcm = rendered.getValue(Sound.GLITCH)
        val gap = SoundSynth.SAMPLE_RATE / 50
        var gaps = 0
        var run = 0
        for (sample in pcm) {
            if (abs(sample.toInt()) < 33) {
                run++
            } else {
                if (run >= gap) gaps++
                run = 0
            }
        }
        if (run >= gap) gaps++

        assertTrue("$gaps gaps", gaps >= 3)
    }

    /** The energy of each whole [window] of [pcm]. */
    private fun energies(pcm: ShortArray, window: Int): List<Double> =
        (0 until pcm.size / window).map { w -> (w * window until (w + 1) * window).sumOf { pcm[it].toDouble() * pcm[it] } }

    /** The strength of [hz] in [pcm] (Goertzel). */
    private fun level(pcm: ShortArray, hz: Double): Double {
        val coefficient = 2 * cos(2 * PI * hz / SoundSynth.SAMPLE_RATE)
        var previous = 0.0
        var beforeThat = 0.0
        for (sample in pcm) {
            val current = sample + coefficient * previous - beforeThat
            beforeThat = previous
            previous = current
        }
        return sqrt(previous * previous + beforeThat * beforeThat - coefficient * previous * beforeThat)
    }

    private fun crossings(pcm: ShortArray, from: Int, until: Int): Int =
        (from + 1 until until).count { (pcm[it - 1] < 0) != (pcm[it] < 0) }
}
