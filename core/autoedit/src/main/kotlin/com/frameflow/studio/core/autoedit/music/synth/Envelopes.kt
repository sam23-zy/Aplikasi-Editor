package com.frameflow.studio.core.autoedit.music.synth

import kotlin.math.ceil

/**
 * Attack, decay, sustain and release: a linear rise over [attackS] to 1, an exponential fall
 * towards [sustain] with time constant [decayS] while the note is held for [lengthFrames], then a
 * release that falls 60 dB in [releaseS]. It is [finished] once that release is over.
 */
internal class Adsr(
    attackS: Double,
    decayS: Double,
    private val sustain: Double,
    releaseS: Double,
    sampleRate: Int,
    private val lengthFrames: Int,
) {
    private val attackFrames = (attackS * sampleRate).coerceAtLeast(1.0)
    private val decay = decayPerSample(decayS, sampleRate)
    private val release = t60PerSample(releaseS, sampleRate)
    private val endFrames = lengthFrames + ceil(releaseS * sampleRate).toInt()
    private var age = 0
    private var falling = 1.0
    private var level = 0.0

    val finished: Boolean get() = age >= endFrames

    fun next(): Float {
        level = when {
            age >= endFrames -> 0.0
            age >= lengthFrames -> level * release
            age < attackFrames -> age / attackFrames
            else -> {
                falling *= decay
                sustain + (1.0 - sustain) * falling
            }
        }
        age++
        return level.toFloat()
    }
}
