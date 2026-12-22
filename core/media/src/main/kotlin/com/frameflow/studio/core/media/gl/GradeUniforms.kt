package com.frameflow.studio.core.media.gl

import com.frameflow.studio.core.media.color.CurveTable
import com.frameflow.studio.core.media.color.Lut3d
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** The data the grade shader reads from textures, laid out as it expects. */
object GradeUniforms {

    /**
     * [lut] as an RGBA8 image `size²` wide and `size` high: each blue slice side by side, so
     * entry (r, g, b) is at texel (x = b·size + r, y = g).
     */
    fun lutAtlas(lut: Lut3d): ByteBuffer {
        val n = lut.size
        val width = n * n
        val pixels = ByteBuffer.allocateDirect(width * n * 4).order(ByteOrder.nativeOrder())
        for (g in 0 until n) for (b in 0 until n) for (r in 0 until n) {
            val entry = ((b * n + g) * n + r) * 3
            val texel = (g * width + b * n + r) * 4
            pixels.put(texel, byte(lut.data[entry]))
            pixels.put(texel + 1, byte(lut.data[entry + 1]))
            pixels.put(texel + 2, byte(lut.data[entry + 2]))
            pixels.put(texel + 3, 0xFF.toByte())
        }
        return pixels
    }

    /** [table] as a 256×1 RGBA8 image, one texel per entry. */
    fun curveTexture(table: CurveTable): ByteBuffer {
        val pixels = ByteBuffer.allocateDirect(CurveTable.ENTRIES * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until CurveTable.ENTRIES) {
            pixels.put(i * 4, byte(table.red[i]))
            pixels.put(i * 4 + 1, byte(table.green[i]))
            pixels.put(i * 4 + 2, byte(table.blue[i]))
            pixels.put(i * 4 + 3, 0xFF.toByte())
        }
        return pixels
    }

    /**
     * How far one output pixel reaches in the source texture, along its u and v: the source
     * pixels per output pixel (the [cropped] picture, as shown, over the [output] size) divided by
     * the [source] texture's size.
     */
    fun sourceStep(cropped: PixelSize, source: PixelSize, output: PixelSize): FloatArray {
        val perOutputPixel = (cropped.width.toFloat() / output.width + cropped.height.toFloat() / output.height) / 2f
        return floatArrayOf(perOutputPixel / source.width, perOutputPixel / source.height)
    }

    private fun byte(value: Float): Byte = (value.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
}
