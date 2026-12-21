package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AspectRatio(val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0) { "Aspect ratio must be positive: $width:$height" }
    }

    val value: Float get() = width.toFloat() / height

    override fun toString(): String = "$width:$height"

    companion object {
        val Portrait9x16 = AspectRatio(9, 16)
        val Landscape16x9 = AspectRatio(16, 9)
        val Square = AspectRatio(1, 1)
        val Portrait4x5 = AspectRatio(4, 5)
        val Cinema21x9 = AspectRatio(21, 9)
    }
}

/** Output resolution, named after the short side of the frame. */
@Serializable
enum class ResolutionPreset(val shortSidePx: Int) {
    P480(480),
    P720(720),
    P1080(1080),
    P1440(1440),
    P2160(2160),
}

@Serializable
data class Canvas(
    val aspectRatio: AspectRatio,
    val resolution: ResolutionPreset,
    val frameRate: Int,
    val backgroundArgb: Long = 0xFF000000,
) {
    val outputWidth: Int get() = outputSize().first
    val outputHeight: Int get() = outputSize().second

    private fun outputSize(): Pair<Int, Int> {
        val short = resolution.shortSidePx
        return if (aspectRatio.width <= aspectRatio.height) {
            short to even(short.toLong() * aspectRatio.height / aspectRatio.width)
        } else {
            even(short.toLong() * aspectRatio.width / aspectRatio.height) to short
        }
    }

    private fun even(value: Long): Int = (value - value % 2).toInt()
}

object CanvasRules {
    fun resolveAspect(choice: AspectChoice, assets: List<MediaAsset>): AspectRatio {
        choice.ratio?.let { return it }
        val first = assets.firstOrNull { it.isVisual && it.width > 0 && it.height > 0 }
            ?: return AspectRatio.Portrait9x16
        return when {
            first.displayWidth > first.displayHeight -> AspectRatio.Landscape16x9
            first.displayWidth < first.displayHeight -> AspectRatio.Portrait9x16
            else -> AspectRatio.Square
        }
    }

    /** A photo project keeps the photo's own proportions (rotation applied), reduced: 3000×4000 → 3:4. */
    fun photoAspect(photo: MediaAsset): AspectRatio {
        val width = photo.displayWidth
        val height = photo.displayHeight
        if (width <= 0 || height <= 0) return AspectRatio.Portrait9x16
        val divisor = gcd(width, height)
        return AspectRatio(width / divisor, height / divisor)
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
