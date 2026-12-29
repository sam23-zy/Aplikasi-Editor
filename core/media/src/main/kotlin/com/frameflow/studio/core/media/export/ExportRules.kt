package com.frameflow.studio.core.media.export

import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.preview.RenderTarget
import com.frameflow.studio.core.media.render.RenderPlan
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What a person chose for a video export. [frameRate] is a maximum: faster footage is thinned to
 * it and slower footage keeps its own frames. [audioKbps] is the AAC bitrate. [maxVideoBps], when
 * set, caps the video bitrate: Compress sets it so a copy is never larger than its video.
 */
data class VideoExportSettings(
    val resolution: ResolutionPreset,
    val frameRate: Int,
    val codec: VideoCodec,
    val quality: ExportQuality,
    val audioKbps: Int,
    val maxVideoBps: Int? = null,
    /** Made by the phone's software encoders only, as Settings asks when hardware encoding is off. */
    val softwareEncoders: Boolean = false,
)

/** The rules behind the export choices: what this device can make, at what bitrate, how big the file is, and its name. */
object ExportRules {
    val FRAME_RATES = listOf(24, 25, 30, 50, 60)
    val AUDIO_KBPS = listOf(128, 192, 256, 320)

    /** Recommended H.264 bitrates at 30 fps, in Mbit/s. */
    private val BASE_MBPS = mapOf(
        ResolutionPreset.P480 to 2.5,
        ResolutionPreset.P720 to 5.0,
        ResolutionPreset.P1080 to 10.0,
        ResolutionPreset.P1440 to 16.0,
        ResolutionPreset.P2160 to 35.0,
    )
    /** The bitrate of the silent track of an export in which nothing plays sound. */
    const val SILENT_AUDIO_BPS = 32_000

    private const val HIGH_FRAME_RATE = 30
    private const val HIGH_FRAME_RATE_FACTOR = 1.5
    private const val H265_FACTOR = 0.6
    private const val MAX_NAME_CHARS = 80
    private const val NAMELESS = "FRAMEFLOW"
    private const val FORBIDDEN = "\\/:*?\"<>|"
    private val WHITESPACE = Regex("\\s+")
    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss", Locale.ROOT)

    /**
     * The video bitrate in bit/s: the table's for [resolution], ×1.5 above 30 fps, ×0.6 for H.265,
     * times the [quality] factor, within what [codec]'s encoders take.
     */
    fun videoBitrate(resolution: ResolutionPreset, frameRate: Int, codec: VideoCodec, quality: ExportQuality, catalog: EncoderCatalog): Int {
        var bitsPerSecond = BASE_MBPS.getValue(resolution) * 1_000_000
        if (frameRate > HIGH_FRAME_RATE) bitsPerSecond *= HIGH_FRAME_RATE_FACTOR
        if (codec == VideoCodec.H265) bitsPerSecond *= H265_FACTOR
        val wanted = (bitsPerSecond * quality.factor).roundToInt()
        return catalog.bitrateRange(codec)?.let(wanted::coerceIn) ?: wanted
    }

    /**
     * The video bitrate in bit/s that [settings] ask for: the table's, no higher than their
     * [VideoExportSettings.maxVideoBps], within what the codec's encoders take.
     */
    fun videoBitrate(settings: VideoExportSettings, catalog: EncoderCatalog): Int {
        val wanted = videoBitrate(settings.resolution, settings.frameRate, settings.codec, settings.quality, catalog)
        val capped = settings.maxVideoBps?.let { minOf(wanted, it) } ?: wanted
        return catalog.bitrateRange(settings.codec)?.let(capped::coerceIn) ?: capped
    }

    /**
     * The resolutions, smallest first, that an encoder makes in [aspect]'s shape at [frameRate];
     * none with a short side above [maxShortSide], so a compressed video is never enlarged. Can be empty.
     */
    fun resolutions(
        aspect: AspectRatio,
        frameRate: Int,
        codec: VideoCodec,
        catalog: EncoderCatalog,
        maxShortSide: Int? = null,
    ): List<ResolutionPreset> = ResolutionPreset.entries.filter { resolution ->
        (maxShortSide == null || resolution.shortSidePx <= maxShortSide) && makes(aspect, resolution, frameRate, codec, catalog)
    }

    /** The frame rates, lowest first, that an encoder makes at [resolution] in [aspect]'s shape. */
    fun frameRates(aspect: AspectRatio, resolution: ResolutionPreset, codec: VideoCodec, catalog: EncoderCatalog): List<Int> =
        FRAME_RATES.filter { makes(aspect, resolution, it, codec, catalog) }

    /** The file's likely size in bytes: both bitrates over the length. */
    fun estimateBytes(durationUs: Long, videoBps: Int, audioBps: Int): Long = (videoBps.toLong() + audioBps) * durationUs / 8_000_000

    /** The frame an export of a project in [aspect]'s shape is made at. */
    fun target(aspect: AspectRatio, settings: VideoExportSettings): RenderTarget.Export {
        val canvas = Canvas(aspect, settings.resolution, settings.frameRate)
        return RenderTarget.Export(canvas.outputWidth, canvas.outputHeight, settings.frameRate)
    }

    /**
     * "<name> 2026-12-22 14.05.09.<extension>" at [nowMillis] in [zone]. The name keeps no
     * characters file systems refuse, does not start with a dot, and is cut to 80 characters.
     */
    fun fileName(name: String, nowMillis: Long, zone: ZoneId, extension: String): String =
        "${safeName(name)} ${STAMP.format(Instant.ofEpochMilli(nowMillis).atZone(zone))}.$extension"

    /**
     * "<name> compressed.mp4" for a compressed copy of the video called [name], whose own extension
     * is dropped. The name is made safe as in [fileName].
     */
    fun compressedName(name: String): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        return "${safeName(base)} compressed.mp4"
    }

    /** Whether anything [plan] renders is heard: a clip or sound with sound, at a volume above zero, on a track that is not muted. */
    fun hasSound(plan: RenderPlan): Boolean = plan.hasSound

    /**
     * The AAC bitrate asked of the encoder: the setting, or [SILENT_AUDIO_BPS] when nothing plays
     * sound, so a silent track of a long export does not take a music track's room.
     */
    fun audioBitrate(settings: VideoExportSettings, hasSound: Boolean): Int = if (hasSound) settings.audioKbps * 1_000 else SILENT_AUDIO_BPS

    private fun makes(aspect: AspectRatio, resolution: ResolutionPreset, frameRate: Int, codec: VideoCodec, catalog: EncoderCatalog): Boolean {
        val canvas = Canvas(aspect, resolution, frameRate)
        return catalog.supports(codec, canvas.outputWidth, canvas.outputHeight, frameRate)
    }

    private fun safeName(name: String): String {
        val cleaned = name
            .replace(WHITESPACE, " ")
            .map { if (it in FORBIDDEN || it.isISOControl()) '_' else it }
            .joinToString("")
            .trim()
            .trimStart('.', ' ')
        return cleaned.cutTo(MAX_NAME_CHARS).trimEnd().ifEmpty { NAMELESS }
    }

    /** At most [max] characters, never ending on half of a pair (an emoji, say). */
    private fun String.cutTo(max: Int): String {
        if (length <= max) return this
        return substring(0, if (this[max - 1].isHighSurrogate()) max - 1 else max)
    }
}
