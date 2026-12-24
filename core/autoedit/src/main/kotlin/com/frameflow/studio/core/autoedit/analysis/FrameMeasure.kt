package com.frameflow.studio.core.autoedit.analysis

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Measures frames given as ARGB pixels, row by row. */
object FrameMeasure {
    const val LUMA_BINS = 16
    const val HUE_BINS = 12

    private const val DARK = 0.02f
    private const val BRIGHT = 0.98f
    private const val SHARPNESS_FLOOR = 0.05f
    private const val MIN_HUE_WEIGHT = 1e-6
    private const val LUMA_WEIGHT = 0.6f
    private const val HUE_WEIGHT = 0.4f

    fun measure(argb: IntArray, width: Int, height: Int): FrameMetrics {
        require(width > 0 && height > 0 && argb.size >= width * height) { "A frame of $width×$height needs that many pixels" }
        val count = width * height
        val luma = FloatArray(count)
        val lumaBins = FloatArray(LUMA_BINS)
        val hueBins = DoubleArray(HUE_BINS)
        var hueWeight = 0.0
        var clipped = 0
        var sumRg = 0.0
        var sumYb = 0.0
        for (i in 0 until count) {
            val c = argb[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val y = lumaOf(r, g, b)
            luma[i] = y
            if (y < DARK || y > BRIGHT) clipped++
            lumaBins[(y * LUMA_BINS).toInt().coerceIn(0, LUMA_BINS - 1)] += 1f
            sumRg += r - g
            sumYb += 0.5f * (r + g) - b
            val high = max(r, max(g, b))
            val delta = high - min(r, min(g, b))
            if (delta > 0f) {
                val saturation = delta / high
                hueBins[hueBin(r, g, b, high, delta)] += saturation.toDouble()
                hueWeight += saturation
            }
        }
        val meanLuma = luma.average()
        var spread = 0.0
        for (y in luma) spread += (y - meanLuma) * (y - meanLuma)
        val meanRg = sumRg / count
        val meanYb = sumYb / count
        var spreadRg = 0.0
        var spreadYb = 0.0
        for (i in 0 until count) {
            val c = argb[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val rg = r - g - meanRg
            val yb = 0.5f * (r + g) - b - meanYb
            spreadRg += rg * rg
            spreadYb += yb * yb
        }
        val colourfulness = sqrt(spreadRg / count + spreadYb / count) + 0.3 * sqrt(meanRg * meanRg + meanYb * meanYb)
        return FrameMetrics(
            meanLuma = meanLuma.toFloat(),
            contrast = sqrt(spread / count).toFloat(),
            sharpness = (laplacianVariance(luma, width, height) / (meanLuma + SHARPNESS_FLOOR)).toFloat(),
            colourfulness = colourfulness.toFloat(),
            clipped = clipped.toFloat() / count,
            lumaHistogram = lumaBins.map { it / count },
            hueHistogram = if (hueWeight < MIN_HUE_WEIGHT) List(HUE_BINS) { 0f } else hueBins.map { (it / hueWeight).toFloat() },
        )
    }

    /** The frame's luma at [outWidth]×[outHeight], each output pixel the area average of what it covers. */
    fun luma(argb: IntArray, width: Int, height: Int, outWidth: Int, outHeight: Int): FloatArray {
        require(width > 0 && height > 0 && outWidth > 0 && outHeight > 0 && argb.size >= width * height)
        val full = FloatArray(width * height) { i ->
            val c = argb[i]
            lumaOf(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
        }
        if (outWidth == width && outHeight == height) return full
        val columns = coverage(width, outWidth)
        val rows = coverage(height, outHeight)
        return FloatArray(outWidth * outHeight) { o ->
            val ox = o % outWidth
            val oy = o / outWidth
            var sum = 0.0
            var weight = 0.0
            val rowSpan = rows[oy]
            val columnSpan = columns[ox]
            for (r in rowSpan.indices) {
                val y = rowSpan.first + r
                for (c in columnSpan.indices) {
                    val w = rowSpan.weights[r] * columnSpan.weights[c]
                    sum += full[y * width + columnSpan.first + c] * w
                    weight += w
                }
            }
            (sum / weight).toFloat()
        }
    }

    /** The mean absolute difference of two lumas of the same size. */
    fun motion(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Motion compares lumas of one size" }
        if (a.isEmpty()) return 0f
        var sum = 0.0
        for (i in a.indices) sum += abs(a[i] - b[i])
        return (sum / a.size).toFloat()
    }

    /** How far apart two frames look: 0.6 of the luma histograms' distance and 0.4 of the hues', each half the L1 distance. */
    fun distance(a: FrameMetrics, b: FrameMetrics): Float =
        LUMA_WEIGHT * halfL1(a.lumaHistogram, b.lumaHistogram) + HUE_WEIGHT * halfL1(a.hueHistogram, b.hueHistogram)

    private fun halfL1(a: List<Float>, b: List<Float>): Float {
        var sum = 0f
        for (i in a.indices) sum += abs(a[i] - b[i])
        return sum / 2f
    }

    private fun lumaOf(r: Float, g: Float, b: Float): Float = 0.299f * r + 0.587f * g + 0.114f * b

    private fun hueBin(r: Float, g: Float, b: Float, high: Float, delta: Float): Int {
        val hue = when (high) {
            r -> 60f * ((g - b) / delta).mod(6f)
            g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        return (hue / 30f).toInt().mod(HUE_BINS)
    }

    /** The variance of the four-neighbour Laplacian over the interior; written as differences, so a flat frame gives exactly 0. */
    private fun laplacianVariance(luma: FloatArray, width: Int, height: Int): Double {
        if (width < 3 || height < 3) return 0.0
        var sum = 0.0
        var squares = 0.0
        var count = 0
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val centre = luma[row + x]
                val laplacian = (luma[row + x - 1] - centre) + (luma[row + x + 1] - centre) +
                    (luma[row - width + x] - centre) + (luma[row + width + x] - centre)
                sum += laplacian
                squares += laplacian * laplacian
                count++
            }
        }
        val mean = sum / count
        return (squares / count - mean * mean).coerceAtLeast(0.0)
    }

    /** The input pixels from [first] that one output pixel covers, with how much of each. */
    private class Span(val first: Int, val weights: DoubleArray) {
        val indices: IntRange get() = weights.indices
    }

    private fun coverage(inSize: Int, outSize: Int): Array<Span> {
        val scale = inSize.toDouble() / outSize
        return Array(outSize) { o ->
            val start = o * scale
            val end = min((o + 1) * scale, inSize.toDouble())
            val first = floor(start).toInt().coerceIn(0, inSize - 1)
            val weights = ArrayList<Double>()
            var i = first
            while (i < inSize && i < end) {
                weights += min(end, i + 1.0) - max(start, i.toDouble())
                i++
            }
            if (weights.isEmpty()) weights += 1.0
            Span(first, weights.toDoubleArray())
        }
    }
}
