package com.frameflow.studio.core.ai.cutout

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Writes 8-bit greyscale PNGs, as masks are stored. */
object GreyPng {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    /** A PNG of [grey], [width] × [height] values row by row: colour type 0, one IDAT, no filtering. */
    fun encode(width: Int, height: Int, grey: ByteArray): ByteArray {
        require(width > 0 && height > 0) { "Empty picture: $width × $height" }
        require(grey.size.toLong() == width.toLong() * height) { "${grey.size} values for $width × $height" }
        val rows = ByteArray((width + 1) * height)
        for (y in 0 until height) System.arraycopy(grey, y * width, rows, y * (width + 1) + 1, width) // filter byte 0: none
        val out = ByteArrayOutputStream(rows.size / 4 + 64)
        out.write(SIGNATURE)
        out.chunk("IHDR", ByteBuffer.allocate(13).putInt(width).putInt(height).put(8).put(0).put(0).put(0).put(0).array())
        out.chunk("IDAT", deflated(rows))
        out.chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun deflated(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream(data.size / 4 + 64)
            val buffer = ByteArray(64 * 1024)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun ByteArrayOutputStream.chunk(type: String, data: ByteArray) {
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
