package com.frameflow.studio.core.ai.cloud.photo

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EraseBlendTest {
    private val size = 200
    private val original = Random(7).let { random -> IntArray(size * size) { random.nextInt() or (0xFF shl 24) } }
    private val answer = IntArray(size * size) { GREEN }

    /** A brushed disc of radius 40 at the centre. */
    private val mask = ByteArray(size * size) { i ->
        val x = i % size - 100
        val y = i / size - 100
        if (x * x + y * y <= 40 * 40) 255.toByte() else 0
    }

    @Test
    fun outsideTheBrushEveryPixelStays() {
        val out = EraseBlend.blend(original, answer, mask, size, size, feather = 4)

        (0 until size * size).filter { mask[it] == 0.toByte() }.forEach { assertEquals(original[it], out[it]) }
    }

    @Test
    fun theMiddleOfTheBrushIsTheAnswer() = assertEquals(GREEN, EraseBlend.blend(original, answer, mask, size, size, 4)[100 * size + 100])

    @Test
    fun theEdgeFadesInward() {
        val out = EraseBlend.blend(original, answer, mask, size, size, 4)
        val edge = 100 * size + 139 // just inside the disc's edge

        assertNotEquals(original[edge], out[edge])
        assertNotEquals(GREEN, out[edge])
    }

    @Test
    fun aBrushAtTheEdgeOfThePictureIsNotFadedThere() {
        val corner = ByteArray(size * size) { i -> if (i % size < 30 && i / size < 30) 255.toByte() else 0 }

        assertEquals(GREEN, EraseBlend.blend(original, answer, corner, size, size, 4)[0])
    }

    @Test
    fun theInputsAreNotChanged() {
        val before = original.copyOf()

        EraseBlend.blend(original, answer, mask, size, size, 4)

        assertTrue(before.contentEquals(original))
    }

    @Test
    fun theFeatherIsAHundredthOfTheLongSideAndAtLeastTwo() {
        assertEquals(2, EraseBlend.featherOf(100))
        assertEquals(3, EraseBlend.featherOf(250))
        assertEquals(30, EraseBlend.featherOf(3000))
    }

    private companion object {
        const val GREEN = 0xFF00FF00.toInt()
    }
}
