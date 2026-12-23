package com.frameflow.studio.core.media.effects

import com.frameflow.studio.core.model.EffectKind
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectShadersTest {
    /** Unit tests run in the module's directory. */
    private fun shaderOf(kind: EffectKind): File = File("src/main/assets", EffectShaders.fragmentOf(kind))

    @Test
    fun everyKindHasAShader() {
        assertEquals("shaders/frameflow_effect_light_leak.frag", EffectShaders.fragmentOf(EffectKind.LIGHT_LEAK))
        for (kind in EffectKind.entries) assertTrue("no shader for $kind", shaderOf(kind).isFile)
        assertTrue(File("src/main/assets", EffectShaders.VERTEX).isFile)
    }

    @Test
    fun everyShaderIsGlslEs100WithTheCommonUniforms() {
        for (kind in EffectKind.entries) {
            val source = shaderOf(kind).readText()
            assertTrue("$kind is not GLSL ES 1.00", source.startsWith("#version 100\n"))
            for (uniform in COMMON_UNIFORMS) assertTrue("$kind lacks `$uniform`", source.contains(uniform))
        }
    }

    @Test
    fun uniforms_atZeroIntensityMoveNothing() {
        for (kind in EffectKind.entries) {
            val at = EffectUniforms.at(kind, intensity = 0f, timeUs = 1_234_567)
            assertArrayEquals("$kind shifts", FloatArray(12), at.shifts, 0f)
            assertEquals("$kind split", 0f, at.split, 0f)
        }
    }

    @Test
    fun uniforms_timeIsInSeconds() {
        assertEquals(1.5f, EffectUniforms.at(EffectKind.FILM, 1f, 1_500_000).timeSeconds, 1e-6f)
        assertEquals(-0.25f, EffectUniforms.at(EffectKind.FILM, 1f, -250_000).timeSeconds, 1e-6f)
    }

    @Test
    fun uniforms_grainChanges24TimesASecond() {
        val first = EffectUniforms.at(EffectKind.FILM, 1f, 0).seed
        assertEquals(first, EffectUniforms.at(EffectKind.FILM, 1f, 41_000).seed, 0f)
        assertNotEquals(first, EffectUniforms.at(EffectKind.FILM, 1f, 42_000).seed, 0f)
        assertTrue(first in 0f..1f)
    }

    @Test
    fun uniforms_phasesFollowTheirPeriods() {
        assertEquals(0.25f, EffectUniforms.at(EffectKind.VHS, 1f, 1_000_000).phase, 1e-6f)
        assertEquals(0.25f, EffectUniforms.at(EffectKind.VHS, 1f, 5_000_000).phase, 1e-6f)
        assertEquals(0.5f, EffectUniforms.at(EffectKind.LIGHT_LEAK, 1f, 3_500_000).phase, 1e-6f)
        assertEquals(0.4f, EffectUniforms.at(EffectKind.WAVE, 1f, 3_000_000).phase, 1e-5f)
        assertEquals(0.75f, EffectUniforms.at(EffectKind.VHS, 1f, -1_000_000).phase, 1e-6f)
    }

    @Test
    fun uniforms_shakeMovesSmoothlyWithinOne() {
        var previous = EffectUniforms.at(EffectKind.SHAKE, 1f, 0).motion
        var moved = 0f
        for (ms in 1..2_000) {
            val now = EffectUniforms.at(EffectKind.SHAKE, 1f, ms * 1_000L).motion
            assertTrue(now.all { it in -1f..1f })
            // 8 Hz noise moves at most a few hundredths in a millisecond.
            assertTrue("jumped at $ms ms", kotlin.math.abs(now[0] - previous[0]) < 0.05f && kotlin.math.abs(now[1] - previous[1]) < 0.05f)
            moved = maxOf(moved, kotlin.math.abs(now[0]))
            previous = now
        }
        assertTrue("barely moved: $moved", moved > 0.3f)
    }

    @Test
    fun uniforms_glitchHoldsForATwelfthOfASecondAndSkipsSomeSteps() {
        val steps = (0L until 240L).map { step -> EffectUniforms.at(EffectKind.GLITCH, 1f, step * 1_000_000 / 12 + 1_000) }
        // Within a step nothing changes.
        assertArrayEquals(steps[5].shifts, EffectUniforms.at(EffectKind.GLITCH, 1f, 5 * 1_000_000L / 12 + 80_000).shifts, 0f)
        val glitched = steps.count { it.split > 0f }
        // At full strength about 80% of steps glitch; at none, about 30% would, with nothing moved.
        assertTrue("$glitched of 240 glitched", glitched in 160..220)
        assertTrue(steps.filter { it.split == 0f }.all { at -> at.shifts.all { it == 0f } })
        val weak = (0L until 240L).count { step -> EffectGlitch.glitches(step, 0f) }
        assertTrue("$weak of 240 glitched at none", weak in 45..100)
    }

    private companion object {
        val COMMON_UNIFORMS = listOf(
            "uniform sampler2D uSource;",
            "uniform float uIntensity;",
            "uniform float uTime;",
            "uniform vec2 uFrameSize;",
            "uniform vec2 uTexelSize;",
        )
    }
}
