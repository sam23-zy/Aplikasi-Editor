package com.frameflow.studio.core.media.color

import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertSame
import org.junit.Test

class Lut3dTest {

    private fun Lut3d.at(r: Float, g: Float, b: Float): FloatArray = FloatArray(3).also { sample(r, g, b, it) }

    @Test
    fun identitySamplesItsInput() {
        val lut = Lut3d.identity(Lut3d.RENDER_SIZE)
        val random = Random(3)

        repeat(50) {
            val (r, g, b) = Triple(random.nextFloat(), random.nextFloat(), random.nextFloat())
            val out = lut.at(r, g, b)
            assertEquals(r, out[0], 1e-5f)
            assertEquals(g, out[1], 1e-5f)
            assertEquals(b, out[2], 1e-5f)
        }
        val clamped = lut.at(-1f, 2f, Float.NaN)
        assertEquals(listOf(0f, 1f, 0f), clamped.toList())
    }

    @Test
    fun bakeIsRedFastest() {
        val lut = Lut3d.bake(2) { }

        assertEquals(2 * 2 * 2 * 3, lut.data.size)
        assertEquals(listOf(1f, 0f, 0f), lut.data.slice(3..5), "entry 1 is r=1, g=0, b=0")
        assertEquals(listOf(0f, 1f, 0f), lut.data.slice(6..8), "entry 2 is r=0, g=1, b=0")
        assertEquals(listOf(0f, 0f, 1f), lut.data.slice(12..14), "entry 4 is r=0, g=0, b=1")
    }

    @Test
    fun resampleKeepsIdentity() {
        val small = Lut3d.identity(17)
        val resampled = small.resampled()

        assertEquals(Lut3d.RENDER_SIZE, resampled.size)
        val identity = Lut3d.identity(Lut3d.RENDER_SIZE)
        resampled.data.forEachIndexed { i, v -> assertEquals(identity.data[i], v, 1e-5f, "value $i") }
        assertSame(small, small.resampled(17))
    }

    @Test
    fun trilinearBetweenEntries() {
        val product = Lut3d.bake(2) { p -> val v = p[0] * p[1]; p[0] = v; p[1] = v; p[2] = v }

        assertEquals(0.25f, product.at(0.5f, 0.5f, 0f)[0], 1e-6f)
        assertEquals(0.25f, product.at(0.25f, 1f, 0.7f)[1], 1e-6f)
        assertEquals(1f, product.at(1f, 1f, 1f)[2], 1e-6f)
    }
}
