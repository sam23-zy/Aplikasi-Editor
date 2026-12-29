package com.frameflow.studio.core.media.capabilities

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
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

    /** Whether [codec] has both a hardware encoder and a software one, so a person can choose between them. */
    fun hasBothKinds(codec: VideoCodec): Boolean

    /** The same answers from the software encoders alone. */
    fun softwareOnly(): EncoderCatalog
}

/**
 * Whether exports keep to the software encoders: Settings turned hardware encoding off, on a phone
 * with both kinds of H.264 encoder. Elsewhere the switch is hidden, so a saved "off" (restored from
 * another phone) never leaves an export without the encoders this phone has.
 */
fun EncoderCatalog.usesSoftwareOnly(hardwareEncoding: Boolean): Boolean = !hardwareEncoding && hasBothKinds(VideoCodec.H264)

/** The encoders an export may use: all of them, or the software ones when hardware encoding is off. */
fun EncoderCatalog.forHardware(enabled: Boolean): EncoderCatalog = if (usesSoftwareOnly(enabled)) softwareOnly() else this

/** One encoder's own answer for a frame size and rate. */
internal fun interface EncoderCheck {
    fun fits(width: Int, height: Int, frameRate: Double): Boolean
}

/** One of the device's video encoders; [software] when it runs on the processor rather than a video chip. */
internal class VideoEncoder(
    val codec: VideoCodec,
    val bitrates: IntRange?,
    val software: Boolean = false,
    private val check: EncoderCheck,
) {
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

    override fun hasBothKinds(codec: VideoCodec): Boolean {
        val kinds = encoders.filter { it.codec == codec }.map { it.software }.toSet()
        return kinds.size == 2
    }

    override fun softwareOnly(): EncoderCatalog = software

    private val software: EncoderCatalog by lazy { AndroidEncoderCatalog { encoders.filter { it.software } } }
}

/** Encoders Android names as its own software ones, for phones older than Android 10 that cannot say. */
internal fun isSoftwareCodecName(name: String): Boolean =
    SOFTWARE_PREFIXES.any { name.startsWith(it, ignoreCase = true) }

private val SOFTWARE_PREFIXES = listOf("OMX.google.", "c2.android.")

/** Whether this codec runs on the processor rather than a video chip: Android 10 and later say so. */
internal fun MediaCodecInfo.runsInSoftware(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isSoftwareOnly else isSoftwareCodecName(name)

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
            VideoEncoder(codec, bitrates, info.runsInSoftware(), capabilities.toCheck())
        }
    }

private fun MediaCodecInfo.VideoCapabilities.toCheck() = EncoderCheck { width, height, frameRate ->
    runCatching { areSizeAndRateSupported(width, height, frameRate) }.getOrDefault(false)
}
