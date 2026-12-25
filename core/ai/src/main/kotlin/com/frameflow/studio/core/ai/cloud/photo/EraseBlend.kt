package com.frameflow.studio.core.ai.cloud.photo

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Puts the erased answer back into the photo only where it was brushed: the weight is the mask
 * softened inward (never outward) by two box blurs, so every pixel outside the brush is kept as it
 * was and the brush's edge fades into the photo.
 */
object EraseBlend {
    private const val MIN_FEATHER = 2
    private const val FEATHER_SHARE = 0.01
    private const val FULL = 255

    /** The fade for a tile whose long side is [tileLongSide] px: a hundredth of it, at least 2 px. */
    fun featherOf(tileLongSide: Int): Int = max(MIN_FEATHER, (FEATHER_SHARE * tileLongSide).roundToInt())

    /**
     * [original] with [answer] mixed in by the weight `min(mask, blur(mask)) / 255`, every channel
     * (alpha too); all three are [width] × [height], row by row. The inputs are not changed.
     */
    fun blend(original: IntArray, answer: IntArray, mask: ByteArray, width: Int, height: Int, feather: Int): IntArray {
        val size = width * height
        require(original.size == size && answer.size == size && mask.size == size) { "Sizes differ from $width × $height" }
        val blurred = boxBlur(boxBlur(mask, width, height, feather), width, height, feather)
        val out = IntArray(size)
        for (i in 0 until size) {
            val weight = min(mask[i].toInt() and FULL, blurred[i].toInt() and FULL)
            out[i] = when (weight) {
                0 -> original[i]
                FULL -> answer[i]
                else -> mix(original[i], answer[i], weight)
            }
        }
        return out
    }

    private fun mix(from: Int, to: Int, weight: Int): Int {
        val keep = FULL - weight
        var mixed = 0
        var shift = 0
        while (shift < 32) {
            val channel = (((from ushr shift) and FULL) * keep + ((to ushr shift) and FULL) * weight + FULL / 2) / FULL
            mixed = mixed or (channel shl shift)
            shift += 8
        }
        return mixed
    }

    /** A box blur of [radius] across, then down; the picture's edge is repeated beyond it. */
    private fun boxBlur(values: ByteArray, width: Int, height: Int, radius: Int): ByteArray {
        if (radius <= 0) return values.copyOf()
        val span = 2 * radius + 1
        val across = ByteArray(values.size)
        for (y in 0 until height) {
            val row = y * width
            var sum = 0
            for (k in -radius..radius) sum += values[row + k.coerceIn(0, width - 1)].toInt() and FULL
            for (x in 0 until width) {
                across[row + x] = ((sum + span / 2) / span).toByte()
                sum += (values[row + (x + radius + 1).coerceAtMost(width - 1)].toInt() and FULL) -
                    (values[row + (x - radius).coerceAtLeast(0)].toInt() and FULL)
            }
        }
        val down = ByteArray(values.size)
        val sums = IntArray(width)
        for (k in -radius..radius) {
            val row = k.coerceIn(0, height - 1) * width
            for (x in 0 until width) sums[x] += across[row + x].toInt() and FULL
        }
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) down[row + x] = ((sums[x] + span / 2) / span).toByte()
            val enter = (y + radius + 1).coerceAtMost(height - 1) * width
            val leave = (y - radius).coerceAtLeast(0) * width
            for (x in 0 until width) sums[x] += (across[enter + x].toInt() and FULL) - (across[leave + x].toInt() and FULL)
        }
        return down
    }
}
