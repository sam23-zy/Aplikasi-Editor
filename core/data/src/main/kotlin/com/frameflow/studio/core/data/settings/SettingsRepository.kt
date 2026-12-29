package com.frameflow.studio.core.data.settings

import com.frameflow.studio.core.datastore.SettingsDataSource
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.VideoCodec
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun setTheme(mode: ThemeMode)

    suspend fun setDefaultResolution(resolution: ResolutionPreset)

    suspend fun setDefaultFrameRate(fps: Int)

    suspend fun setDefaultAspect(aspect: AspectChoice)

    suspend fun setPhotoDurationMs(durationMs: Long)

    suspend fun setExportCodec(codec: VideoCodec)

    suspend fun setExportQuality(quality: ExportQuality)

    suspend fun setPhotoFormat(format: PhotoFormat)

    /** One of [AppSettings.PHOTO_QUALITIES]. */
    suspend fun setPhotoQuality(quality: Int)

    suspend fun setHardwareEncoding(on: Boolean)
}

class DefaultSettingsRepository @Inject constructor(
    private val source: SettingsDataSource,
) : SettingsRepository {
    override val settings: Flow<AppSettings> = source.settings

    override suspend fun setTheme(mode: ThemeMode) = source.setTheme(mode)

    override suspend fun setDefaultResolution(resolution: ResolutionPreset) = source.setDefaultResolution(resolution)

    override suspend fun setDefaultFrameRate(fps: Int) = source.setDefaultFrameRate(fps)

    override suspend fun setDefaultAspect(aspect: AspectChoice) = source.setDefaultAspect(aspect)

    override suspend fun setPhotoDurationMs(durationMs: Long) = source.setPhotoDurationMs(durationMs)

    override suspend fun setExportCodec(codec: VideoCodec) = source.setExportCodec(codec)

    override suspend fun setExportQuality(quality: ExportQuality) = source.setExportQuality(quality)

    override suspend fun setPhotoFormat(format: PhotoFormat) = source.setPhotoFormat(format)

    override suspend fun setPhotoQuality(quality: Int) = source.setPhotoQuality(quality)

    override suspend fun setHardwareEncoding(on: Boolean) = source.setHardwareEncoding(on)
}
