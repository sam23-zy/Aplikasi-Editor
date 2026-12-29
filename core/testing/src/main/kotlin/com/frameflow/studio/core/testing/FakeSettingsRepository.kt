package com.frameflow.studio.core.testing

import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.VideoCodec
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)

    /** When set, every change fails with it, as it does when storage is full. */
    var writeFailure: IOException? = null

    override suspend fun setTheme(mode: ThemeMode) = write { it.copy(themeMode = mode) }

    override suspend fun setDefaultResolution(resolution: ResolutionPreset) =
        write { it.copy(defaultResolution = resolution) }

    override suspend fun setDefaultFrameRate(fps: Int) = write { it.copy(defaultFrameRate = fps) }

    override suspend fun setDefaultAspect(aspect: AspectChoice) = write { it.copy(defaultAspect = aspect) }

    override suspend fun setPhotoDurationMs(durationMs: Long) = write { it.copy(photoDurationMs = durationMs) }

    override suspend fun setExportCodec(codec: VideoCodec) = write { it.copy(exportCodec = codec) }

    override suspend fun setExportQuality(quality: ExportQuality) = write { it.copy(exportQuality = quality) }

    override suspend fun setPhotoFormat(format: PhotoFormat) = write { it.copy(photoFormat = format) }

    override suspend fun setPhotoQuality(quality: Int) = write { it.copy(photoQuality = quality) }

    override suspend fun setHardwareEncoding(on: Boolean) = write { it.copy(hardwareEncoding = on) }

    private fun write(change: (AppSettings) -> AppSettings) {
        writeFailure?.let { throw it }
        settings.update(change)
    }
}
