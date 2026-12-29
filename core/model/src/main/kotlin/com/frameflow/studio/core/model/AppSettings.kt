package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** What the user picks for new projects; [AUTO] follows the first photo or video. */
@Serializable
enum class AspectChoice(val ratio: AspectRatio?) {
    AUTO(null),
    R9_16(AspectRatio.Portrait9x16),
    R16_9(AspectRatio.Landscape16x9),
    R1_1(AspectRatio.Square),
    R4_5(AspectRatio.Portrait4x5),
    R21_9(AspectRatio.Cinema21x9),
}

enum class ThemeMode { DARK, LIGHT, SYSTEM }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultResolution: ResolutionPreset = ResolutionPreset.P1080,
    val defaultFrameRate: Int = 30,
    val defaultAspect: AspectChoice = AspectChoice.AUTO,
    val photoDurationMs: Long = 3_000,
    /** What the export sheets start from. */
    val exportCodec: VideoCodec = VideoCodec.H264,
    val exportQuality: ExportQuality = ExportQuality.RECOMMENDED,
    val photoFormat: PhotoFormat = PhotoFormat.JPEG,
    /** JPEG and WebP quality, 0–100; PNG keeps every detail. */
    val photoQuality: Int = 92,
    /** Videos are made by the phone's video chip; off, by its software encoders: slower, for chips that make broken files. */
    val hardwareEncoding: Boolean = true,
) {
    val photoDurationUs: Long get() = photoDurationMs * 1_000

    companion object {
        val FRAME_RATES = listOf(24, 25, 30, 50, 60)
        val PHOTO_DURATIONS_MS = listOf(1_000L, 2_000L, 3_000L, 5_000L, 8_000L)
        val PHOTO_QUALITIES = listOf(70, 80, 92, 100)
    }
}
