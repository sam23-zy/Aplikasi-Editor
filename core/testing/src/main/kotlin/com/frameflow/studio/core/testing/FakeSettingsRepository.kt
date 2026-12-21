package com.frameflow.studio.core.testing

import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)

    override suspend fun setTheme(mode: ThemeMode) = settings.update { it.copy(themeMode = mode) }

    override suspend fun setDefaultResolution(resolution: ResolutionPreset) =
        settings.update { it.copy(defaultResolution = resolution) }

    override suspend fun setDefaultFrameRate(fps: Int) = settings.update { it.copy(defaultFrameRate = fps) }

    override suspend fun setDefaultAspect(aspect: AspectChoice) = settings.update { it.copy(defaultAspect = aspect) }

    override suspend fun setPhotoDurationMs(durationMs: Long) = settings.update { it.copy(photoDurationMs = durationMs) }
}
