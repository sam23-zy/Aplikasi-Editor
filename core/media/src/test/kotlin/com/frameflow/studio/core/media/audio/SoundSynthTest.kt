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
    fun twelveSounds() {
        assertEquals(12, Sound.entries.size)
        assertEquals(12, Sound.entries.map { it.id }.toSet().size)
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
