package com.frameflow.studio.core.media.capabilities

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import com.frameflow.studio.core.model.VideoCodec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The device's video encoders: which codecs they make, at which sizes and frame rates, and at
 * which bitrates. Export offers only what they can make, so nothing promises 4K, 60 fps or H.265
 * that the hardware lacks.
 */
interface EncoderCatalog {
    /** Whether any encoder makes [codec]. */
    fun has(codec: VideoCodec): Boolean

    /**
     * Whether an encoder makes [codec] at [width]×[height] and [frameRate]. Either orientation
     * counts, as export can turn the frame for the encoder.
     */
    fun supports(codec: VideoCodec, width: Int, height: Int, frameRate: Int): Boolean

    /** The bitrates, in bit/s, from the lowest any of [codec]'s encoders takes to the highest; null without one. */
    fun bitrateRange(codec: VideoCodec): IntRange?
}

/** One encoder's own answer for a frame size and rate. */
internal fun interface EncoderCheck {
    fun fits(width: Int, height: Int, frameRate: Double): Boolean
}

/** One of the device's video encoders. */
internal class VideoEncoder(val codec: VideoCodec, val bitrates: IntRange?, private val check: EncoderCheck) {
    fun fits(width: Int, height: Int, frameRate: Double): Boolean = check.fits(width, height, frameRate)
}

/** The catalog of this device's encoders, read once. A device whose codec list cannot be read has none. */
@Singleton
class AndroidEncoderCatalog internal constructor(readEncoders: () -> List<VideoEncoder>) : EncoderCatalog {

    @Inject
    constructor() : this(::deviceVideoEncoders)

    private val encoders: List<VideoEncoder> by lazy { runCatching(readEncoders).getOrDefault(emptyList()) }

    override fun has(codec: VideoCodec): Boolean = encoders.any { it.codec == codec }

    override fun supports(codec: VideoCodec, width: Int, height: Int, frameRate: Int): Boolean {
        val rate = frameRate.toDouble()
        return encoders.any { it.codec == codec && (it.fits(width, height, rate) || it.fits(height, width, rate)) }
    }

    override fun bitrateRange(codec: VideoCodec): IntRange? {
        val ranges = encoders.filter { it.codec == codec }.mapNotNull { it.bitrates }
        if (ranges.isEmpty()) return null
        return ranges.minOf { it.first }..ranges.maxOf { it.last }
    }
}

/**
 * Whether this device can encode H.264, which every export can use, at a size and frame rate.
 * Settings offer only the new-project formats it can make.
 */
fun interface VideoEncoderCapabilities {
    fun supports(width: Int, height: Int, frameRate: Int): Boolean
}

/** The catalog's H.264 answers. */
@Singleton
class AndroidVideoEncoderCapabilities @Inject constructor(private val catalog: EncoderCatalog) : VideoEncoderCapabilities {
    override fun supports(width: Int, height: Int, frameRate: Int): Boolean = catalog.supports(VideoCodec.H264, width, height, frameRate)
}

/** The device's encoders for the codecs export uses, in the order the device lists them. */
internal fun deviceVideoEncoders(): List<VideoEncoder> = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    .filter { it.isEncoder }
    .flatMap { info ->
        VideoCodec.entries.mapNotNull { codec ->
            if (info.supportedTypes.none { it.equals(codec.mimeType, ignoreCase = true) }) return@mapNotNull null
            val capabilities = runCatching { info.getCapabilitiesForType(codec.mimeType).videoCapabilities }.getOrNull()
                ?: return@mapNotNull null
            val bitrates = runCatching { capabilities.bitrateRange.let { it.lower..it.upper } }.getOrNull()
            VideoEncoder(codec, bitrates, capabilities.toCheck())
        }
    }

private fun MediaCodecInfo.VideoCapabilities.toCheck() = EncoderCheck { width, height, frameRate ->
    runCatching { areSizeAndRateSupported(width, height, frameRate) }.getOrDefault(false)
}
