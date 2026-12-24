package com.frameflow.studio.core.autoedit.music.synth

import com.frameflow.studio.core.autoedit.music.Bus
import com.frameflow.studio.core.autoedit.music.Instrument
import com.frameflow.studio.core.autoedit.music.NoteEvent
import com.frameflow.studio.core.autoedit.music.Score
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Renders a [Score] to 16-bit interleaved stereo, block by block: only the sounding voices, one
 * block per bus and the effects' own buffers are held, so memory stays flat whatever the length.
 * Every voice owns its noise, and everything runs sample by sample in order, so the samples are
 * the same whatever the block size. The output is exactly [totalFrames] long; its last 50 ms fade
 * to silence.
 */
class ScoreRenderer(private val score: Score, private val sampleRate: Int = 48_000) {
    val totalFrames: Long = score.frames(sampleRate)

    init {
        require(score.bpm > 0 && score.bars > 0 && score.beatsPerBar > 0) { "A score has a tempo and at least one bar" }
        require(sampleRate > 0) { "A sample rate is positive" }
    }

    fun render(blockFrames: Int = 4_096, sink: (pcm: ShortArray, frames: Int) -> Unit) {
        require(blockFrames > 0) { "A block holds at least one frame" }
        val framesPerBeat = 60.0 / score.bpm * sampleRate
        val notes = score.events.withIndex()
            .map { (index, event) -> Note(index, startFrame(event, framesPerBeat), event) }
            .filter { it.startFrame in 0 until totalFrames }
            .sortedWith(compareBy({ it.startFrame }, { it.index }))
        val kicks = notes.filter { it.event.instrument == Instrument.KICK }.map { it.startFrame }.distinct().toLongArray()
        val mix = score.mix
        val buses = Bus.entries
        val gains = FloatArray(buses.size) { decibels(mix.gainDb[buses[it]] ?: 0f) }
        val reverbSends = FloatArray(buses.size) { mix.reverbSend[buses[it]] ?: 0f }
        val delaySends = FloatArray(buses.size) { mix.delaySend[buses[it]] ?: 0f }
        val ducked = BooleanArray(buses.size) { buses[it] == Bus.PAD || buses[it] == Bus.BASS }
        val master = decibels(mix.masterGainDb)
        val busLeft = Array(buses.size) { FloatArray(blockFrames) }
        val busRight = Array(buses.size) { FloatArray(blockFrames) }
        val reverb = Reverb(sampleRate)
        val delay = TempoDelay((mix.delayBeats * framesPerBeat).roundToInt(), sampleRate)
        val dcLeft = DcBlocker(sampleRate)
        val dcRight = DcBlocker(sampleRate)
        val limiter = Limiter(CEILING, sampleRate)
        val duck = Ducker(mix.duck.coerceIn(0f, 1f), sampleRate)
        val fadeFrames = (FADE_S * sampleRate).roundToLong().coerceAtMost(totalFrames).coerceAtLeast(1)
        val out = ShortArray(blockFrames * 2)
        var outFrames = 0
        val active = ArrayList<Sounding>()
        var nextNote = 0
        var nextKick = 0
        var emitted = 0L
        val inputFrames = totalFrames + limiter.latency
        var blockStart = 0L
        while (blockStart < inputFrames) {
            val count = minOf(blockFrames.toLong(), inputFrames - blockStart).toInt()
            for (b in buses.indices) {
                busLeft[b].fill(0f, 0, count)
                busRight[b].fill(0f, 0, count)
            }
            while (nextNote < notes.size && notes[nextNote].startFrame < blockStart + count) {
                val note = notes[nextNote++]
                val length = max(1L, (note.event.lengthBeats * framesPerBeat).roundToLong()).coerceAtMost(Int.MAX_VALUE.toLong())
                val voice = note.event.instrument.voice(
                    pitch = note.event.pitch,
                    velocity = note.event.velocity,
                    lengthFrames = length.toInt(),
                    sampleRate = sampleRate,
                    rng = Rng(score.seed * SEED_MIX + note.index),
                )
                active += Sounding(voice, note.event.instrument.bus.ordinal, note.startFrame)
            }
            val iterator = active.iterator()
            while (iterator.hasNext()) {
                val sounding = iterator.next()
                val from = max(0L, sounding.startFrame - blockStart).toInt()
                val still = sounding.voice.render(busLeft[sounding.bus], busRight[sounding.bus], from, count - from)
                if (!still) iterator.remove()
            }
            for (i in 0 until count) {
                val frame = blockStart + i
                while (nextKick < kicks.size && kicks[nextKick] == frame) {
                    duck.trigger()
                    nextKick++
                }
                val duckGain = duck.next()
                var dryLeft = 0f
                var dryRight = 0f
                var reverbIn = 0f
                var delayLeft = 0f
                var delayRight = 0f
                for (b in buses.indices) {
                    val gain = if (ducked[b]) gains[b] * duckGain else gains[b]
                    val l = busLeft[b][i] * gain
                    val r = busRight[b][i] * gain
                    dryLeft += l
                    dryRight += r
                    reverbIn += (l + r) * 0.5f * reverbSends[b]
                    delayLeft += l * delaySends[b]
                    delayRight += r * delaySends[b]
                }
                reverb.process(reverbIn)
                delay.process(delayLeft, delayRight)
                val left = dcLeft.process(dryLeft + reverb.outLeft + delay.outLeft) * master
                val right = dcRight.process(dryRight + reverb.outRight + delay.outRight) * master
                limiter.process(left, right)
                if (frame < limiter.latency) continue
                val outFrame = frame - limiter.latency
                val remaining = totalFrames - outFrame
                val fade = if (remaining < fadeFrames) (remaining.toFloat() / fadeFrames).pow(2) else 1f
                out[outFrames * 2] = pcm(limiter.outLeft * fade)
                out[outFrames * 2 + 1] = pcm(limiter.outRight * fade)
                outFrames++
                if (outFrames == blockFrames) {
                    sink(out, outFrames)
                    emitted += outFrames
                    outFrames = 0
                }
            }
            blockStart += count
        }
        if (outFrames > 0) {
            sink(out, outFrames)
            emitted += outFrames
        }
        check(emitted == totalFrames) { "Rendered $emitted of $totalFrames frames" }
    }

    private fun startFrame(event: NoteEvent, framesPerBeat: Double): Long {
        val fraction = event.beat - floor(event.beat)
        val beat = if (abs(fraction - 0.5) < SWING_TOLERANCE) event.beat + score.mix.swing.coerceIn(0f, 1f) / 6.0 else event.beat
        return (beat * framesPerBeat).roundToLong()
    }

    private class Note(val index: Int, val startFrame: Long, val event: NoteEvent)

    private class Sounding(val voice: Voice, val bus: Int, val startFrame: Long)

    /** How far the ducked buses dip under each kick: down over 4 ms, back with a 100 ms time constant, never jumping. */
    private class Ducker(private val depth: Float, sampleRate: Int) {
        private val attackFrames = (0.004 * sampleRate).roundToInt().coerceAtLeast(1)
        private val recovery = decayPerSample(0.1, sampleRate).toFloat()
        private var sinceKick = Int.MAX_VALUE
        private var dip = 0f

        fun trigger() {
            sinceKick = 0
        }

        fun next(): Float {
            if (sinceKick < attackFrames) {
                dip = max(dip, depth * (sinceKick + 1) / attackFrames)
                sinceKick++
            } else {
                dip = flushed(dip * recovery)
            }
            return 1f - dip
        }
    }

    private companion object {
        /** −1 dBFS. */
        val CEILING = 10.0.pow(-1.0 / 20).toFloat()
        const val FADE_S = 0.05
        const val SWING_TOLERANCE = 1e-6
        const val SEED_MIX = -0x61c8864680b583ebL

        fun decibels(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

        fun pcm(x: Float): Short = (x * 32_767f).roundToInt().coerceIn(-32_768, 32_767).toShort()
    }
}
