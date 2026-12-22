package com.frameflow.studio.core.media.capabilities

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether this device can encode H.264 video, the format export uses, at a size and frame rate.
 * Settings offer only what it can make, so nothing promises 4K or 60 fps the hardware lacks.
 */
fun interface VideoEncoderCapabilities {
    fun supports(width: Int, height: Int, frameRate: Int): Boolean
}

/** One encoder's own answer for a frame size and rate. */
internal fun interface EncoderCheck {
    fun fits(width: Int, height: Int, frameRate: Double): Boolean
}

/**
 * Asks the device's H.264 encoders, read once; either orientation counts, as export can rotate.
 * A device whose codec list cannot be read supports nothing, so only current choices are offered.
 */
@Singleton
class AndroidVideoEncoderCapabilities internal constructor(readEncoders: () -> List<EncoderCheck>) :
    VideoEncoderCapabilities {

    @Inject
    constructor() : this(::h264Encoders)

    private val encoders: List<EncoderCheck> by lazy { runCatching(readEncoders).getOrDefault(emptyList()) }

    override fun supports(width: Int, height: Int, frameRate: Int): Boolean {
        val rate = frameRate.toDouble()
        return encoders.any { it.fits(width, height, rate) || it.fits(height, width, rate) }
    }
}

internal fun h264Encoders(): List<EncoderCheck> = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    .filter { it.isEncoder && it.supportedTypes.any { type -> type.equals(H264, ignoreCase = true) } }
    .mapNotNull { runCatching { it.getCapabilitiesForType(H264).videoCapabilities }.getOrNull() }
    .map { capabilities -> capabilities.toCheck() }

private fun MediaCodecInfo.VideoCapabilities.toCheck() = EncoderCheck { width, height, frameRate ->
    runCatching { areSizeAndRateSupported(width, height, frameRate) }.getOrDefault(false)
}

private const val H264 = MediaFormat.MIMETYPE_VIDEO_AVC
