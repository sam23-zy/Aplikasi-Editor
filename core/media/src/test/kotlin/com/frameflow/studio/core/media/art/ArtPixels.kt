package com.frameflow.studio.core.media.art

import android.graphics.Bitmap
import android.graphics.Color

/** The share of pixels with any alpha at all. */
internal fun Bitmap.coveredShare(): Float {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return pixels.count { Color.alpha(it) > 0 }.toFloat() / pixels.size
}

internal fun Bitmap.alphaAt(x: Int, y: Int): Int = Color.alpha(getPixel(x, y))

/** Whether any pixel within [band] of an edge has alpha above [minAlpha]. */
internal fun Bitmap.drawsInEdgeBand(band: Float, minAlpha: Int = 0): Boolean {
    val bandX = (width * band).toInt()
    val bandY = (height * band).toInt()
    val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    for (y in 0 until height) for (x in 0 until width) {
        val inBand = x < bandX || x >= width - bandX || y < bandY || y >= height - bandY
        if (inBand && Color.alpha(pixels[y * width + x]) > minAlpha) return true
    }
    return false
}

/** A hash of every pixel. */
internal fun Bitmap.pixelHash(): Int = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.contentHashCode()

internal fun channelsNear(expected: Int, actual: Int, tolerance: Int): Boolean =
    listOf(Color::alpha, Color::red, Color::green, Color::blue).all { channel -> kotlin.math.abs(channel(expected) - channel(actual)) <= tolerance }
