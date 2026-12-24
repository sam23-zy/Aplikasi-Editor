package com.frameflow.studio.core.autoedit.music

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.beat.BeatTracker
import com.frameflow.studio.core.autoedit.music.synth.ScoreRenderer
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class MusicTracksTest {

    @Test
    fun everyTrackHasTheBarsItsTempoGives() {
        for (track in MusicTrack.entries) {
            assertEquals(0, track.bars % 4, "${track.id} has ${track.bars} bars")
            assertTrue(track.durationUs in 90_000_000L..110_000_000L, "${track.id} lasts ${track.durationUs} µs")
            assertEquals(track.score().frames(RATE), rendered.getValue(track).frames, track.id)
        }
    }

    @Test
    fun everyTrackRendersTheSameTwice() {
        for (track in MusicTrack.entries) {
            assertEquals(rendered.getValue(track).hash, measure(track).hash, "${track.id} rendered differently")
        }
    }

    @Test
    fun everyTrackPeaksAtMinusOneDb() {
        for (track in MusicTrack.entries) {
            val peak = rendered.getValue(track).peakDb
            assertTrue(peak in -1.1..-0.9, "${track.id} peaks at $peak dBFS")
        }
    }

    @Test
    fun everyTrackSitsInTheLoudnessRange() {
        for (track in MusicTrack.entries) {
            val rms = rendered.getValue(track).rmsDb
            assertTrue(rms in -18.0..-12.0, "${track.id} has an RMS of $rms dBFS")
        }
    }

    @Test
    fun noTrackHasAnOffset() {
        for (track in MusicTrack.entries) {
            val render = rendered.getValue(track)
            assertTrue(abs(render.meanLeft) < 0.001 && abs(render.meanRight) < 0.001, "${track.id} is offset by ${render.meanLeft}, ${render.meanRight}")
        }
    }

    @Test
    fun beatTrackerRecoversEveryTempo() {
        for (track in MusicTrack.entries) {
            val grid = rendered.getValue(track).tracked
            assertTrue(abs(grid.bpm - track.bpm) <= 0.015 * track.bpm, "${track.id} at ${track.bpm} BPM tracked as ${grid.bpm}")
            assertTrue(!grid.isWeak, "${track.id} tracked with confidence ${grid.confidence}")
        }
    }

    @Test
    fun exactGridsFollowTheScore() {
        for (track in MusicTrack.entries) {
            val grid = track.beatGrid()
            assertEquals(track.bars * 4, grid.beatsUs.size, track.id)
            assertEquals(track.bpm.toDouble(), grid.bpm, track.id)
            assertTrue(grid.beatsUs.last() < track.durationUs, track.id)
            assertEquals(grid.beatsUs.filterIndexed { index, _ -> index % 4 == 0 }, grid.downbeatsUs, track.id)
        }
    }

    @Test
    fun idsAreUniqueAndFound() {
        assertEquals(MusicTrack.entries.size, MusicTrack.entries.map { it.id }.toSet().size)
        for (track in MusicTrack.entries) assertEquals(track, MusicTrack.byId(track.id))
        assertNull(MusicTrack.byId("nope"))
    }

    /** What the tests need from one render: a hash, its levels, and the beat tracker's reading of it. */
    private class Rendered(
        val hash: String,
        val frames: Long,
        val peakDb: Double,
        val rmsDb: Double,
        val meanLeft: Double,
        val meanRight: Double,
        val tracked: BeatGrid,
    )

    private companion object {
        const val RATE = 48_000

        /** Every track rendered once per run; only these figures are kept, not the sound. */
        val rendered: Map<MusicTrack, Rendered> by lazy { MusicTrack.entries.associateWith { measure(it) } }

        fun measure(track: MusicTrack): Rendered {
            val renderer = ScoreRenderer(track.score(), RATE)
            val digest = MessageDigest.getInstance("SHA-256")
            val mono = FloatArray((renderer.totalFrames / 2 + 1).toInt())
            var frames = 0L
            var peak = 0
            var squares = 0.0
            var sumLeft = 0.0
            var sumRight = 0.0
            var pending = 0f
            var decimated = 0
            val bytes = ByteArray(4_096 * 4)
            renderer.render { pcm, count ->
                for (i in 0 until count) {
                    val left = pcm[i * 2].toInt()
                    val right = pcm[i * 2 + 1].toInt()
                    bytes[i * 4] = left.toByte()
                    bytes[i * 4 + 1] = (left shr 8).toByte()
                    bytes[i * 4 + 2] = right.toByte()
                    bytes[i * 4 + 3] = (right shr 8).toByte()
                    peak = max(peak, max(abs(left), abs(right)))
                    squares += left.toDouble() * left + right.toDouble() * right
                    sumLeft += left
                    sumRight += right
                    val sample = (left + right) / 65_536f
                    if ((frames + i) % 2 == 0L) {
                        pending = sample
                    } else {
                        mono[decimated++] = (pending + sample) / 2
                    }
                }
                digest.update(bytes, 0, count * 4)
                frames += count
            }
            val full = 32_768.0
            return Rendered(
                hash = digest.digest().joinToString("") { "%02x".format(it) },
                frames = frames,
                peakDb = 20 * log10(peak / full),
                rmsDb = 20 * log10(sqrt(squares / (frames * 2)) / full),
                meanLeft = sumLeft / frames / full,
                meanRight = sumRight / frames / full,
                tracked = BeatTracker.analyze(mono.copyOf(decimated), RATE / 2),
            )
        }
    }
}
