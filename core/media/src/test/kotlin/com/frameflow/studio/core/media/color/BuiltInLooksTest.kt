package com.frameflow.studio.core.media.color

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test

class BuiltInLooksTest {

    private fun looked(name: String, r: Float, g: Float, b: Float) = floatArrayOf(r, g, b).also { BuiltInLooks.apply(name, it) }

    private val ramp: List<FloatArray> = buildList {
        for (v in listOf(0.1f, 0.4f, 0.7f, 0.95f)) add(floatArrayOf(v, v, v))
        add(floatArrayOf(0.9f, 0.2f, 0.1f))
        add(floatArrayOf(0.1f, 0.6f, 0.3f))
        add(floatArrayOf(0.2f, 0.3f, 0.8f))
        add(floatArrayOf(0.8f, 0.7f, 0.2f))
    }

    @Test
    fun twelveDistinctNamesInOrder() {
        assertEquals(
            listOf("vivid", "warm", "cool", "film", "fade", "mono", "noir", "teal_orange", "vintage", "pastel", "dusk", "matte"),
            BuiltInLooks.names,
        )
        assertNull(BuiltInLooks.lut("sepia"))
        assertSame(BuiltInLooks.lut("film"), BuiltInLooks.lut("film"), "baked once")
    }

    @Test
    fun everyLookStaysInRange() {
        val random = Random(5)
        for (name in BuiltInLooks.names) repeat(300) {
            val out = looked(name, random.nextFloat(), random.nextFloat(), random.nextFloat())
            out.forEach { assertTrue(it in 0f..1f, "$name gave ${out.toList()}") }
        }
    }

    @Test
    fun monoAndNoirAreGrey() {
        for (name in listOf("mono", "noir")) for (colour in ramp) {
            val out = looked(name, colour[0], colour[1], colour[2])
            assertEquals(out[0], out[1], 1e-6f, name)
            assertEquals(out[1], out[2], 1e-6f, name)
        }
        assertEquals(ColorMath.luma(0.9f, 0.2f, 0.1f), looked("mono", 0.9f, 0.2f, 0.1f)[0], 1e-6f)
    }

    @Test
    fun warmWarmsCoolCools() {
        val warm = looked("warm", 0.5f, 0.5f, 0.5f)
        val cool = looked("cool", 0.5f, 0.5f, 0.5f)

        assertTrue(warm[0] > warm[2], warm.toList().toString())
        assertTrue(cool[2] > cool[0], cool.toList().toString())
    }

    @Test
    fun everyLookChangesAColourRamp() {
        for (name in BuiltInLooks.names) {
            val changed = ramp.any { colour ->
                val out = looked(name, colour[0], colour[1], colour[2])
                (0..2).any { abs(out[it] - colour[it]) > 1f / 255 }
            }
            assertTrue(changed, "$name changes nothing")
        }
    }

    @Test
    fun lutMatchesTheFunction() {
        val random = Random(9)
        val out = FloatArray(3)
        for (name in BuiltInLooks.names) {
            val lut = assertNotNull(BuiltInLooks.lut(name))
            assertEquals(Lut3d.RENDER_SIZE, lut.size)

            // On the grid the table is the look itself.
            val n = (lut.size - 1).toFloat()
            for ((r, g, b) in listOf(Triple(0, 0, 0), Triple(32, 32, 32), Triple(5, 17, 29), Triple(32, 0, 16))) {
                lut.sample(r / n, g / n, b / n, out)
                val exact = looked(name, r / n, g / n, b / n)
                for (i in 0..2) assertEquals(exact[i], out[i], 1e-6f, "$name on the grid")
            }

            // Between grid points it is within a fraction of a level on average, and stays close
            // even where a channel reaches 0 or 1 inside a cell.
            var sum = 0.0
            var worst = 0f
            repeat(2_000) {
                val (r, g, b) = Triple(random.nextFloat(), random.nextFloat(), random.nextFloat())
                lut.sample(r, g, b, out)
                val exact = looked(name, r, g, b)
                for (i in 0..2) {
                    val error = abs(exact[i] - out[i])
                    sum += error
                    worst = maxOf(worst, error)
                }
            }
            val mean = sum / 6_000
            assertTrue(mean < 1e-3, "$name mean error $mean")
            assertTrue(worst < 0.015f, "$name worst error $worst")
        }
    }
}
