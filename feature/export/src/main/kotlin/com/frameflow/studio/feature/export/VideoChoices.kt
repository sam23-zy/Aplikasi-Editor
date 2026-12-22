package com.frameflow.studio.feature.export

import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.render.RenderPlan
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec

/** The video sheet's choices: what an encoder on this device makes, around one chosen setting. */
internal object VideoChoices {
    /** AAC's starting rate: clear stereo sound at a small cost in size. */
    const val DEFAULT_AUDIO_KBPS = 192

    private const val BITS_PER_KILOBIT = 1000

    /**
     * Where the sheet starts: the project's resolution, at its frame rate or the nearest lower one an
     * encoder makes it at, in the codec and quality from Settings. When no encoder makes the project's
     * resolution, the largest one that is made. The codec from Settings gives way to H.264 before the
     * resolution does. Null when no encoder makes anything.
     */
    fun initial(canvas: Canvas, defaults: AppSettings, catalog: EncoderCatalog): VideoExportSettings? {
        val aspect = canvas.aspectRatio
        val codecs = listOf(defaults.exportCodec, VideoCodec.H264).distinct().filter(catalog::has)
        val rates = ratesNear(canvas.frameRate)
        fun settings(resolution: ResolutionPreset, rate: Int, codec: VideoCodec) =
            VideoExportSettings(resolution, rate, codec, defaults.exportQuality, DEFAULT_AUDIO_KBPS)
        for (codec in codecs) {
            for (rate in rates) {
                if (canvas.resolution in ExportRules.resolutions(aspect, rate, codec, catalog)) return settings(canvas.resolution, rate, codec)
            }
        }
        for (codec in codecs) {
            for (rate in rates) {
                ExportRules.resolutions(aspect, rate, codec, catalog).lastOrNull()?.let { return settings(it, rate, codec) }
            }
        }
        return null
    }

    /** The resolutions an encoder makes at [choice]'s frame rate and codec. */
    fun resolutions(aspect: AspectRatio, choice: VideoExportSettings, catalog: EncoderCatalog): List<ResolutionPreset> =
        ExportRules.resolutions(aspect, choice.frameRate, choice.codec, catalog)

    /** The frame rates an encoder makes at [choice]'s resolution and codec. */
    fun frameRates(aspect: AspectRatio, choice: VideoExportSettings, catalog: EncoderCatalog): List<Int> =
        ExportRules.frameRates(aspect, choice.resolution, choice.codec, catalog)

    /** The codecs that make [choice]'s resolution at its frame rate. */
    fun codecs(aspect: AspectRatio, choice: VideoExportSettings, catalog: EncoderCatalog): List<VideoCodec> =
        VideoCodec.entries.filter { codec ->
            catalog.has(codec) && choice.frameRate in ExportRules.frameRates(aspect, choice.resolution, codec, catalog)
        }

    /** Each quality's video bitrate, in bit/s, at [choice]'s resolution, rate, codec and cap. */
    fun bitrates(choice: VideoExportSettings, catalog: EncoderCatalog): Map<ExportQuality, Int> =
        ExportQuality.entries.associateWith { ExportRules.videoBitrate(choice.copy(quality = it), catalog) }

    /**
     * How long the file runs: the whole project, an offline clip kept as black and silence so later
     * clips keep their time; 0 when no clip of the main track can be shown.
     */
    fun lengthUs(document: ProjectDocument, offlineAssetIds: Set<String>): Long = lengthUs(RenderPlanner.plan(document, offlineAssetIds))

    fun lengthUs(plan: RenderPlan): Long = if (plan.isEmpty) 0 else plan.lengthUs

    /** The file's likely size in bytes for [settings]: sound counts only when the export has some. */
    fun estimateBytes(plan: RenderPlan, settings: VideoExportSettings, catalog: EncoderCatalog): Long {
        val videoBps = ExportRules.videoBitrate(settings, catalog)
        val audioBps = if (ExportRules.hasSound(plan)) settings.audioKbps * BITS_PER_KILOBIT else 0
        return ExportRules.estimateBytes(lengthUs(plan), videoBps, audioBps)
    }

    /** [rate] first, then the lower rates from the highest, then the higher ones from the lowest. */
    private fun ratesNear(rate: Int): List<Int> =
        ExportRules.FRAME_RATES.filter { it <= rate }.sortedDescending() + ExportRules.FRAME_RATES.filter { it > rate }.sorted()
}
