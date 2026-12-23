package com.frameflow.studio.core.media.effects

import com.frameflow.studio.core.media.render.GlitchPattern
import com.frameflow.studio.core.model.EffectKind
import kotlin.math.floor

/**
 * What an effect's shader is given for one frame, worked out on the CPU so every device animates
 * the same way whatever its shader precision: [timeSeconds] since the clip's start; [seed], a
 * number in 0..1 that changes 24 times a second (grain and noise); [phase], where the kind's
 * cycle is (VHS's tracking band every 4 s, Light leak's drift every 7 s, Wave's 0.8 a second);
 * [motion], a smooth −1..1 drift (Shake's 8 Hz x and y, Film's gate weave in y); and Glitch's
 * band [shifts] and colour [split].
 */
class EffectUniforms(
    val timeSeconds: Float,
    val seed: Float,
    val phase: Float,
    val motion: FloatArray,
    val shifts: FloatArray,
    val split: Float,
) {
    companion object {
        fun at(kind: EffectKind, intensity: Float, timeUs: Long): EffectUniforms {
            val seconds = timeUs / 1_000_000.0
            val glitchStep = EffectGlitch.stepOf(timeUs)
            val glitching = kind == EffectKind.GLITCH && intensity > 0f && EffectGlitch.glitches(glitchStep, intensity)
            return EffectUniforms(
                timeSeconds = seconds.toFloat(),
                seed = GlitchPattern.unit(Math.floorDiv(timeUs * GRAIN_PER_SECOND, 1_000_000L), band = kind.ordinal, salt = 4),
                phase = when (kind) {
                    EffectKind.VHS -> fraction(seconds / VHS_BAND_SECONDS)
                    EffectKind.LIGHT_LEAK -> fraction(seconds / LIGHT_LEAK_SECONDS)
                    EffectKind.WAVE -> fraction(seconds * WAVE_PER_SECOND)
                    else -> 0f
                },
                motion = when (kind) {
                    EffectKind.SHAKE -> floatArrayOf(smooth(timeUs, SHAKE_HZ, salt = 5), smooth(timeUs, SHAKE_HZ, salt = 6))
                    EffectKind.FILM -> floatArrayOf(0f, smooth(timeUs, WEAVE_HZ, salt = 7))
                    else -> floatArrayOf(0f, 0f)
                },
                shifts = if (glitching) GlitchPattern.shifts(glitchStep, intensity) else FloatArray(GlitchPattern.BANDS),
                split = if (glitching) GlitchPattern.split(intensity) else 0f,
            )
        }

        private const val GRAIN_PER_SECOND = 24L
        private const val VHS_BAND_SECONDS = 4.0
        private const val LIGHT_LEAK_SECONDS = 7.0
        private const val WAVE_PER_SECOND = 0.8
        private const val SHAKE_HZ = 8
        private const val WEAVE_HZ = 3

        private fun fraction(x: Double): Float = (x - floor(x)).toFloat()

        /** Noise moving smoothly between random values [perSecond] times a second, in −1..1. */
        private fun smooth(timeUs: Long, perSecond: Int, salt: Int): Float {
            val x = timeUs * perSecond / 1_000_000.0
            val step = floor(x).toLong()
            val f = (x - step).toFloat()
            val eased = f * f * (3f - 2f * f)
            val from = GlitchPattern.unit(step, band = 0, salt = salt) * 2f - 1f
            val to = GlitchPattern.unit(step + 1, band = 0, salt = salt) * 2f - 1f
            return from + (to - from) * eased
        }
    }
}

/** When the Glitch effect glitches: it holds for a twelfth of a second, and a step glitches when its hash is below 0.3 + 0.5·i. */
internal object EffectGlitch {
    private const val STEPS_PER_SECOND = 12L

    fun stepOf(timeUs: Long): Long = Math.floorDiv(timeUs * STEPS_PER_SECOND, 1_000_000L)

    fun glitches(step: Long, amount: Float): Boolean = GlitchPattern.unit(step, band = GlitchPattern.BANDS, salt = 3) < 0.3f + 0.5f * amount
}
