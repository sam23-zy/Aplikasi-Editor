package com.frameflow.studio.core.testing

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/** Writes valid one-colour PNGs without Android's graphics, so view model tests need no native code. */
object TestPng {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private const val RGBA = 6
    private const val EIGHT_BITS = 8

    /** A [width] × [height] PNG of [argb] at [file]: 8-bit RGBA, rows unfiltered. */
    fun write(file: File, width: Int, height: Int, argb: Int = 0xFF336699.toInt()) {
        require(width > 0 && height > 0) { "Empty picture: $width × $height" }
        val row = ByteArray(1 + width * 4) // a filter byte of 0, then the pixels
        for (x in 0 until width) {
            row[1 + x * 4] = (argb ushr 16).toByte()
            row[2 + x * 4] = (argb ushr 8).toByte()
            row[3 + x * 4] = argb.toByte()
            row[4 + x * 4] = (argb ushr 24).toByte()
        }
        val pixels = ByteArrayOutputStream()
        DeflaterOutputStream(pixels).use { deflated -> repeat(height) { deflated.write(row) } }
        val header = ByteBuffer.allocate(13).putInt(width).putInt(height).put(EIGHT_BITS.toByte()).put(RGBA.toByte()).put(0).put(0).put(0).array()
        file.outputStream().buffered().use { out ->
            out.write(SIGNATURE)
            out.chunk("IHDR", header)
            out.chunk("IDAT", pixels.toByteArray())
            out.chunk("IEND", ByteArray(0))
        }
    }

    private fun OutputStream.chunk(type: String, data: ByteArray) {
        val name = type.toByteArray(Charsets.US_ASCII)
        write(ByteBuffer.allocate(4).putInt(data.size).array())
        write(name)
        write(data)
        val crc = CRC32().apply {
            update(name)
            update(data)
        }
        write(ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
    }
}
