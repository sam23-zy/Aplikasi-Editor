package com.frameflow.studio.core.media.text

import kotlin.test.assertContentEquals
import org.junit.Test

class StraightAlphaTest {
    @Test
    fun clearPixelsBesideAVisibleOneTakeItsColour() {
        val pixels = intArrayOf(
            0x00000000, 0xFFFF0000.toInt(), 0x00000000, 0x00000000,
        )

        StraightAlpha.bleed(pixels, width = 4, height = 1)

        // Filtering between the red pixel and its clear neighbour fades red, never toward black.
        assertContentEquals(intArrayOf(0x00FF0000, 0xFFFF0000.toInt(), 0x00FF0000, 0x00000000), pixels)
    }

    @Test
    fun neighboursAboveAndBelowCountToo() {
        val pixels = intArrayOf(
            0x00000000,
            0x80FFFFFF.toInt(),
            0x00000000,
        )

        StraightAlpha.bleed(pixels, width = 1, height = 3)

        assertContentEquals(intArrayOf(0x00FFFFFF, 0x80FFFFFF.toInt(), 0x00FFFFFF), pixels)
    }

    @Test
    fun visiblePixelsAreLeftAsTheyAre() {
        val pixels = intArrayOf(0xFF102030.toInt(), 0x40FFFFFF, 0x01000000)
        val before = pixels.copyOf()

        StraightAlpha.bleed(pixels, width = 3, height = 1)

        assertContentEquals(before, pixels)
    }

    @Test
    fun aClearPixelTakesTheMostVisibleNeighbour() {
        val pixels = intArrayOf(
            0x200000FF, 0x00000000, 0xFFFF0000.toInt(),
        )

        StraightAlpha.bleed(pixels, width = 3, height = 1)

        assertContentEquals(intArrayOf(0x200000FF, 0x00FF0000, 0xFFFF0000.toInt()), pixels)
    }
}
