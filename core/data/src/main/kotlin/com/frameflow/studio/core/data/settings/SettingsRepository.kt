package com.frameflow.studio.core.data.settings

import com.frameflow.studio.core.datastore.SettingsDataSource
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun setTheme(mode: ThemeMode)

    suspend fun setDefaultResolution(resolution: ResolutionPreset)

    suspend fun setDefaultFrameRate(fps: Int)

    suspend fun setDefaultAspect(aspect: AspectChoice)

    suspend fun setPhotoDurationMs(durationMs: Long)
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
}
