package com.frameflow.studio.core.ai.cutout

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Test

class GreyPngTest {
    @Test
    fun writesAGreyPngThatDecodes() {
        val grey = byteArrayOf(0, 64, 127, 128.toByte(), 200.toByte(), 255.toByte())

        val image = ImageIO.read(ByteArrayInputStream(GreyPng.encode(3, 2, grey)))

        assertEquals(3, image.width)
        assertEquals(2, image.height)
        assertEquals(BufferedImage.TYPE_BYTE_GRAY, image.type)
        val values = List(6) { image.raster.getSample(it % 3, it / 3, 0) }
        assertEquals(grey.map { it.toInt() and 0xFF }, values)
    }

    @Test
    fun rejectsWrongSizes() {
        assertFailsWith<IllegalArgumentException> { GreyPng.encode(3, 2, ByteArray(5)) }
        assertFailsWith<IllegalArgumentException> { GreyPng.encode(0, 2, ByteArray(0)) }
    }
}
