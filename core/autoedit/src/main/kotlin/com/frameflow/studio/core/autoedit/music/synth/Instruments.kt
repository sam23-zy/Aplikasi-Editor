package com.frameflow.studio.core.autoedit.music.synth

import com.frameflow.studio.core.autoedit.music.Instrument
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * A new voice for this instrument playing MIDI [pitch] at [velocity] (0..1), held for
 * [lengthFrames]. Drums ring out on their own whatever the length. [rng] is the voice's own, so
 * its noises do not depend on any other voice.
 */
internal fun Instrument.voice(pitch: Int, velocity: Float, lengthFrames: Int, sampleRate: Int, rng: Rng): Voice {
    val v = velocity.coerceIn(0f, 1f)
    val length = lengthFrames.coerceAtLeast(1)
    return when (this) {
        Instrument.KICK -> KickVoice(pitch, v, sampleRate, rng)
        Instrument.SNARE -> SnareVoice(v, sampleRate, rng)
        Instrument.CLAP -> ClapVoice(v, sampleRate, rng)
        Instrument.HAT -> HatVoice(open = pitch == OPEN_HAT, v, sampleRate, rng)
        Instrument.SHAKER -> ShakerVoice(v, sampleRate, rng)
        Instrument.SUB_BASS -> SubBassVoice(pitch, v, length, sampleRate)
        Instrument.SAW_BASS -> SawBassVoice(pitch, v, length, sampleRate)
        Instrument.PAD -> PadVoice(pitch, v, length, sampleRate, rng)
        Instrument.PLUCK -> PluckVoice(pitch, v, length, sampleRate, rng)
        Instrument.EPIANO -> FmVoice(pitch, v, length, sampleRate, FmVoice.Kind.EPIANO)
        Instrument.BELL -> FmVoice(pitch, v, length, sampleRate, FmVoice.Kind.BELL)
        Instrument.LEAD -> PulseVoice(pitch, v, length, sampleRate, PulseVoice.Kind.LEAD)
        Instrument.ARP -> PulseVoice(pitch, v, length, sampleRate, PulseVoice.Kind.ARP)
    }
}

/** General MIDI's open hi-hat: a hat at this pitch rings longer. */
private const val OPEN_HAT = 46

/** A voice that counts its own samples and ends after [endFrames]. */
private abstract class TimedVoice(pan: Float) : Voice {
    private val gains = panGains(pan)
    protected val gainLeft = gains.first
    protected val gainRight = gains.second
    protected var age = 0
    protected abstract val endFrames: Int

    /** The next mono sample. */
    protected abstract fun next(): Float

    final override fun render(left: FloatArray, right: FloatArray, from: Int, count: Int): Boolean {
        for (i in from until from + count) {
            if (age >= endFrames) return false
            val x = next()
            left[i] += x * gainLeft
            right[i] += x * gainRight
            age++
        }
        return age < endFrames
    }
}

/** A sine whose pitch falls from three times its note to the note, over a short click. */
private class KickVoice(pitch: Int, velocity: Float, private val sampleRate: Int, private val rng: Rng) : TimedVoice(0f) {
    private val endHz = frequencyOf(pitch).coerceIn(40.0, 90.0)
    private val startHz = endHz * 3.0
    private val sweepDecay = decayPerSample(0.03, sampleRate)
    private val ampDecay = decayPerSample(0.16, sampleRate)
    private val clickDecay = decayPerSample(0.0008, sampleRate)
    private var sweep = 1.0
    private var amp = velocity.toDouble()
    private var click = velocity * 0.35f
    private var phase = 0.0
    private var lastNoise = 0f
    override val endFrames = framesToSilence(0.16, sampleRate)

    override fun next(): Float {
        phase += (endHz + (startHz - endHz) * sweep) / sampleRate
        val body = SineTable.at(phase) * amp.toFloat()
        val noise = rng.nextSigned()
        val clicked = (noise - lastNoise) * 0.5f * click
        lastNoise = noise
        sweep *= sweepDecay
        amp *= ampDecay
        click *= clickDecay.toFloat()
        return (body + clicked) * LEVEL
    }

    private companion object {
        const val LEVEL = 0.9f
    }
}

/** Noise through a band-pass at 2 kHz over a body of two decaying sines. */
private class SnareVoice(velocity: Float, private val sampleRate: Int, private val rng: Rng) : TimedVoice(0f) {
    private val band = Svf().apply { tune(2_000.0, 0.7, sampleRate) }
    private val bodyDecay = decayPerSample(0.06, sampleRate)
    private val noiseDecay = decayPerSample(0.1, sampleRate)
    private var body = velocity.toDouble()
    private var noise = velocity.toDouble()
    private var phase1 = 0.0
    private var phase2 = 0.0
    override val endFrames = framesToSilence(0.1, sampleRate)

    override fun next(): Float {
        phase1 += 185.0 / sampleRate
        phase2 += 330.0 / sampleRate
        val tone = (SineTable.at(phase1) + 0.6f * SineTable.at(phase2)) * body.toFloat()
        band.process(rng.nextSigned())
        val hiss = band.band * noise.toFloat()
        body *= bodyDecay
        noise *= noiseDecay
        return 0.35f * tone + 1.1f * hiss
    }
}

/** Four quick noise bursts through a band-pass, the last ringing out, over a faint body. */
private class ClapVoice(private val velocity: Float, private val sampleRate: Int, private val rng: Rng) : TimedVoice(0f) {
    private val band = Svf().apply { tune(1_300.0, 1.0, sampleRate) }
    private val spacing = (0.008 * sampleRate).toInt()
    private val burstDecay = decayPerSample(0.005, sampleRate)
    private val tailDecay = decayPerSample(0.11, sampleRate)
    private val bodyDecay = decayPerSample(0.03, sampleRate)
    private var envelope = 0.0
    private var body = velocity.toDouble()
    private var phase = 0.0
    override val endFrames = BURSTS * spacing + framesToSilence(0.11, sampleRate)

    override fun next(): Float {
        val burst = age / spacing
        envelope = if (age % spacing == 0 && burst < BURSTS) 1.0 else envelope * (if (burst >= BURSTS - 1) tailDecay else burstDecay)
        band.process(rng.nextSigned())
        phase += 240.0 / sampleRate
        val tone = SineTable.at(phase) * body.toFloat()
        body *= bodyDecay
        return velocity * (1.6f * band.band * envelope.toFloat()) + 0.15f * tone
    }

    private companion object {
        const val BURSTS = 4
    }
}

/** High-passed noise: short when closed, longer when open. */
private class HatVoice(open: Boolean, velocity: Float, sampleRate: Int, private val rng: Rng) : TimedVoice(0.2f) {
    private val high = Svf().apply { tune(7_500.0, 0.8, sampleRate) }
    private val time = if (open) 0.2 else 0.03
    private val decay = decayPerSample(time, sampleRate)
    private var amp = velocity.toDouble()
    override val endFrames = framesToSilence(time, sampleRate)

    override fun next(): Float {
        high.process(rng.nextSigned())
        val x = high.high * amp.toFloat()
        amp *= decay
        return 0.5f * x
    }
}

/** High-passed noise that swells over 12 ms and then fades. */
private class ShakerVoice(private val velocity: Float, sampleRate: Int, private val rng: Rng) : TimedVoice(-0.3f) {
    private val high = Svf().apply { tune(5_000.0, 0.9, sampleRate) }
    private val rise = (0.012 * sampleRate).toInt().coerceAtLeast(1)
    private val decay = decayPerSample(0.05, sampleRate)
    private var amp = 1.0
    override val endFrames = rise + framesToSilence(0.05, sampleRate)

    override fun next(): Float {
        high.process(rng.nextSigned())
        val level = if (age < rise) age.toFloat() / rise else amp.toFloat().also { amp *= decay }
        return 0.35f * velocity * level * high.high
    }
}

/** A sine, gently saturated so its overtones carry on small speakers. */
private class SubBassVoice(pitch: Int, private val velocity: Float, lengthFrames: Int, sampleRate: Int) : TimedVoice(0f) {
    private val step = frequencyOf(pitch) / sampleRate
    private val envelope = Adsr(0.005, 0.3, 0.8, 0.12, sampleRate, lengthFrames)
    private var phase = 0.0
    override val endFrames = lengthFrames + ceil(0.12 * sampleRate).toInt()

    override fun next(): Float {
        phase += step
        val shaped = tanh(DRIVE * SineTable.at(phase)) / tanh(DRIVE)
        return 0.6f * velocity * envelope.next() * shaped
    }

    private companion object {
        const val DRIVE = 1.6f
    }
}

/** A saw through a two-pole low-pass whose cutoff falls after the attack. */
private class SawBassVoice(pitch: Int, private val velocity: Float, lengthFrames: Int, private val sampleRate: Int) : TimedVoice(0f) {
    private val frequency = frequencyOf(pitch)
    private val step = frequency / sampleRate
    private val saw = Saw(0.0)
    private val filter = Svf()
    private val envelope = Adsr(0.003, 0.25, 0.7, 0.1, sampleRate, lengthFrames)
    private val sweepDecay = decayPerSample(0.12, sampleRate)
    private var sweep = 1.0
    private var subPhase = 0.0
    override val endFrames = lengthFrames + ceil(0.1 * sampleRate).toInt()

    override fun next(): Float {
        if (age % CONTROL_FRAMES == 0) filter.tune(frequency * 2 + 1_200.0 * velocity * sweep, 0.9, sampleRate)
        sweep *= sweepDecay
        filter.process(saw.next(step))
        subPhase += step / 2
        val x = filter.low + 0.3f * SineTable.at(subPhase)
        return 0.45f * velocity * envelope.next() * x
    }
}

/** Three saws a little out of tune with each other, spread left to right, through a low-pass. */
private class PadVoice(pitch: Int, private val velocity: Float, lengthFrames: Int, sampleRate: Int, rng: Rng) : Voice {
    private val steps = DoubleArray(3) { frequencyOf(pitch) * Math.pow(2.0, DETUNE[it] / 12.0) / sampleRate }
    private val saws = Array(3) { Saw(rng.nextDouble()) }
    private val gains = Array(3) { panGains(SPREAD[it]) }
    private val leftFilter = Svf().apply { tune(600.0 + 2_200.0 * velocity, 0.6, sampleRate) }
    private val rightFilter = Svf().apply { tune(600.0 + 2_200.0 * velocity, 0.6, sampleRate) }
    private val envelope = Adsr(0.35, 1.0, 0.8, 1.2, sampleRate, lengthFrames)
    private val endFrames = lengthFrames + ceil(1.2 * sampleRate).toInt()
    private var age = 0

    override fun render(left: FloatArray, right: FloatArray, from: Int, count: Int): Boolean {
        for (i in from until from + count) {
            if (age >= endFrames) return false
            var l = 0f
            var r = 0f
            for (s in 0 until 3) {
                val x = saws[s].next(steps[s])
                l += x * gains[s].first
                r += x * gains[s].second
            }
            leftFilter.process(l)
            rightFilter.process(r)
            val level = 0.18f * velocity * envelope.next()
            left[i] += leftFilter.low * level
            right[i] += rightFilter.low * level
            age++
        }
        return age < endFrames
    }

    private companion object {
        val DETUNE = doubleArrayOf(-0.1, 0.0, 0.1)
        val SPREAD = floatArrayOf(-0.6f, 0f, 0.6f)
    }
}

/**
 * Karplus–Strong: a burst of noise, softer at low velocity, circulating through a delay of one
 * period and a two-point average, losing 60 dB in 1.6 s; a short release follows the note's end.
 */
private class PluckVoice(pitch: Int, private val velocity: Float, private val lengthFrames: Int, sampleRate: Int, rng: Rng) :
    TimedVoice(-0.25f) {
    private val delay = (sampleRate / frequencyOf(pitch) - 0.5).coerceAtLeast(2.0)
    private val buffer = FloatArray(ceil(delay).toInt() + 2)
    private val loss = Math.pow(1e-3, 1.0 / (NATURAL_S * sampleRate / delay)).toFloat()
    private val release = t60PerSample(RELEASE_S, sampleRate).toFloat()
    private var releaseGain = 1f
    private var write = 0
    override val endFrames = min(framesToSilenceT60(NATURAL_S, sampleRate), lengthFrames + ceil(RELEASE_S * sampleRate).toInt())

    init {
        val soften = OnePole(1_500.0 + 6_000.0 * velocity, sampleRate)
        for (i in buffer.indices) buffer[i] = soften.lowPass(rng.nextSigned())
        val mean = buffer.average().toFloat()
        for (i in buffer.indices) buffer[i] -= mean
    }

    override fun next(): Float {
        val size = buffer.size
        val readAt = write - delay
        val a = read(readAt, size)
        val b = read(readAt - 1, size)
        val y = flushed(loss * 0.5f * (a + b))
        buffer[write] = y
        write = (write + 1) % size
        if (age >= lengthFrames) releaseGain *= release
        return 0.7f * velocity * y * releaseGain
    }

    private fun read(at: Double, size: Int): Float {
        var position = at % size
        if (position < 0) position += size
        val i = position.toInt()
        val f = (position - i).toFloat()
        val j = (i + 1) % size
        return buffer[i] + (buffer[j] - buffer[i]) * f
    }

    private companion object {
        const val NATURAL_S = 1.6
        const val RELEASE_S = 0.12

        fun framesToSilenceT60(seconds: Double, sampleRate: Int) = ceil(seconds * sampleRate).toInt()
    }
}

/** Two-operator FM: a sine whose phase another sine moves, by an index that fades after the strike. */
private class FmVoice(pitch: Int, private val velocity: Float, private val lengthFrames: Int, sampleRate: Int, kind: Kind) :
    TimedVoice(kind.pan) {
    enum class Kind(val ratio: Double, val index: Double, val indexS: Double, val decayS: Double, val releaseS: Double, val pan: Float) {
        EPIANO(ratio = 1.0, index = 1.8, indexS = 0.5, decayS = 1.2, releaseS = 0.25, pan = 0.1f),
        BELL(ratio = 3.5, index = 2.5, indexS = 1.2, decayS = 1.4, releaseS = 1.0, pan = 0.3f),
    }

    private val carrierStep = frequencyOf(pitch) / sampleRate
    private val modulatorStep = carrierStep * kind.ratio
    private val indexDecay = decayPerSample(kind.indexS, sampleRate)
    private val ampDecay = decayPerSample(kind.decayS, sampleRate)
    private val release = t60PerSample(kind.releaseS, sampleRate)
    private val attackFrames = (0.002 * sampleRate).toInt().coerceAtLeast(1)
    private var index = kind.index * velocity / (2 * Math.PI)
    private var amp = 1.0
    private var carrier = 0.0
    private var modulator = 0.0
    override val endFrames = min(
        framesToSilence(kind.decayS, sampleRate),
        lengthFrames + ceil(kind.releaseS * sampleRate).toInt(),
    )

    override fun next(): Float {
        modulator += modulatorStep
        carrier += carrierStep
        val x = SineTable.at(carrier + index * SineTable.at(modulator))
        val attack = if (age < attackFrames) age.toFloat() / attackFrames else 1f
        index *= indexDecay
        amp *= if (age >= lengthFrames) release else ampDecay
        return 0.4f * velocity * attack * amp.toFloat() * x
    }
}

/** A pulse wave through a resonant low-pass that closes after the attack; the lead gains a late vibrato. */
private class PulseVoice(pitch: Int, private val velocity: Float, lengthFrames: Int, private val sampleRate: Int, private val kind: Kind) :
    TimedVoice(kind.panFor(pitch)) {
    enum class Kind(
        val width: Double,
        val sweepS: Double,
        val sweepHz: Double,
        val q: Double,
        val attackS: Double,
        val decayS: Double,
        val sustain: Double,
        val releaseS: Double,
        val level: Float,
    ) {
        LEAD(width = 0.4, sweepS = 0.2, sweepHz = 4_000.0, q = 1.4, attackS = 0.01, decayS = 0.25, sustain = 0.75, releaseS = 0.2, level = 0.22f),
        ARP(width = 0.25, sweepS = 0.07, sweepHz = 5_000.0, q = 1.8, attackS = 0.002, decayS = 0.1, sustain = 0.25, releaseS = 0.08, level = 0.2f);

        fun panFor(pitch: Int): Float = if (this == LEAD) 0f else ((pitch % 5) - 2) * 0.15f
    }

    private val frequency = frequencyOf(pitch)
    private val pulse = Pulse(kind.width)
    private val filter = Svf()
    private val envelope = Adsr(kind.attackS, kind.decayS, kind.sustain, kind.releaseS, sampleRate, lengthFrames)
    private val sweepDecay = decayPerSample(kind.sweepS, sampleRate)
    private val vibratoStart = (VIBRATO_AFTER_S * sampleRate).toInt()
    private var sweep = 1.0
    private var vibrato = 0.0
    override val endFrames = lengthFrames + ceil(kind.releaseS * sampleRate).toInt()

    override fun next(): Float {
        if (age % CONTROL_FRAMES == 0) filter.tune(frequency * 1.5 + kind.sweepHz * velocity * sweep, kind.q, sampleRate)
        sweep *= sweepDecay
        var step = frequency / sampleRate
        if (kind == Kind.LEAD && age >= vibratoStart) {
            vibrato += VIBRATO_HZ / sampleRate
            val depth = min(1.0, (age - vibratoStart) / (VIBRATO_RISE_S * sampleRate)) * VIBRATO_DEPTH
            step *= 1.0 + depth * SineTable.at(vibrato)
        }
        filter.process(pulse.next(step))
        return kind.level * velocity * envelope.next() * max(-2f, min(2f, filter.low))
    }

    private companion object {
        const val VIBRATO_AFTER_S = 0.25
        const val VIBRATO_RISE_S = 0.3
        const val VIBRATO_HZ = 5.5
        const val VIBRATO_DEPTH = 0.004
    }
}

/** Filters that follow an envelope are retuned every this many samples, counted by the voice's own age. */
private const val CONTROL_FRAMES = 8
