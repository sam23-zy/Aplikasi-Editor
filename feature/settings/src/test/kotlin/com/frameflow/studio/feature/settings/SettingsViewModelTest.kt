package com.frameflow.studio.feature.settings

import com.frameflow.studio.core.media.capabilities.VideoEncoderCapabilities
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private class FakeLanguageController(var language: AppLanguage = AppLanguage.SYSTEM) : LanguageController {
        val applied = mutableListOf<AppLanguage>()

        override fun current(): AppLanguage = language

        override fun apply(language: AppLanguage) {
            applied += language
            this.language = language
        }
    }

    /** An encoder that can make frames up to [maxShortSide] at up to [maxFps], plus any [extra] limits. */
    private fun encoder(maxShortSide: Int, maxFps: Int, limits: Map<Int, Int> = emptyMap()) =
        VideoEncoderCapabilities { width, height, fps ->
            val shortSide = minOf(width, height)
            shortSide <= maxShortSide && fps <= (limits[shortSide] ?: maxFps)
        }

    private val settings = FakeSettingsRepository()
    private val language = FakeLanguageController()

    private fun TestScope.viewModel(encoder: VideoEncoderCapabilities = encoder(1080, 60)): SettingsViewModel {
        val vm = SettingsViewModel(settings, language, encoder, UnconfinedTestDispatcher(testScheduler))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun showsTheSavedSettings() = runTest {
        settings.settings.value = AppSettings(
            themeMode = ThemeMode.LIGHT,
            defaultResolution = ResolutionPreset.P720,
            defaultFrameRate = 25,
            defaultAspect = AspectChoice.R1_1,
            photoDurationMs = 5_000,
        )
        language.language = AppLanguage.INDONESIAN

        val state = viewModel().uiState.value

        assertTrue(state.loaded)
        assertEquals(ThemeMode.LIGHT, state.theme)
        assertEquals(AppLanguage.INDONESIAN, state.language)
        assertEquals(ResolutionPreset.P720, state.resolution)
        assertEquals(25, state.frameRate)
        assertEquals(AspectChoice.R1_1, state.aspect)
        assertEquals(5_000L, state.photoDurationMs)
    }

    @Test
    fun choosingSixtyFpsPersists() = runTest {
        val vm = viewModel()

        vm.setFrameRate(60)

        assertEquals(60, settings.settings.first().defaultFrameRate)
        assertEquals(60, vm.uiState.value.frameRate)
    }

    @Test
    fun onlyResolutionsTheDeviceCanEncodeAreOffered() = runTest {
        val vm = viewModel(encoder(maxShortSide = 1080, maxFps = 60))

        assertEquals(listOf(ResolutionPreset.P480, ResolutionPreset.P720, ResolutionPreset.P1080), vm.uiState.value.resolutions)
    }

    @Test
    fun onlyFrameRatesTheDeviceCanEncodeAtTheChosenResolutionAreOffered() = runTest {
        val vm = viewModel(encoder(maxShortSide = 2160, maxFps = 60, limits = mapOf(1440 to 30, 2160 to 30)))

        assertEquals(listOf(24, 25, 30, 50, 60), vm.uiState.value.frameRates)

        vm.setResolution(ResolutionPreset.P1440)

        assertEquals(listOf(24, 25, 30), vm.uiState.value.frameRates)
    }

    @Test
    fun aResolutionThatCannotKeepTheFrameRateLowersIt() = runTest {
        settings.settings.value = AppSettings(defaultFrameRate = 60)
        val vm = viewModel(encoder(maxShortSide = 2160, maxFps = 60, limits = mapOf(2160 to 30)))

        vm.setResolution(ResolutionPreset.P2160)

        val saved = settings.settings.first()
        assertEquals(ResolutionPreset.P2160, saved.defaultResolution)
        assertEquals(30, saved.defaultFrameRate)
        assertEquals(30, vm.uiState.value.frameRate)
    }

    @Test
    fun aResolutionThatKeepsTheFrameRateLeavesItAlone() = runTest {
        settings.settings.value = AppSettings(defaultFrameRate = 25)
        val vm = viewModel(encoder(maxShortSide = 2160, maxFps = 60, limits = mapOf(2160 to 30)))

        vm.setResolution(ResolutionPreset.P2160)

        assertEquals(25, settings.settings.first().defaultFrameRate)
    }

    @Test
    fun withoutEncoderInformationOnlyTheCurrentChoicesAreOffered() = runTest {
        val vm = viewModel(VideoEncoderCapabilities { _, _, _ -> false })

        assertEquals(listOf(ResolutionPreset.P1080), vm.uiState.value.resolutions)
        assertEquals(listOf(30), vm.uiState.value.frameRates)
    }

    @Test
    fun themeAspectAndPhotoLengthPersist() = runTest {
        val vm = viewModel()

        vm.setTheme(ThemeMode.SYSTEM)
        vm.setAspect(AspectChoice.R9_16)
        vm.setPhotoDuration(8_000)

        val saved = settings.settings.first()
        assertEquals(ThemeMode.SYSTEM, saved.themeMode)
        assertEquals(AspectChoice.R9_16, saved.defaultAspect)
        assertEquals(8_000L, saved.photoDurationMs)
    }

    @Test
    fun choosingALanguageAppliesIt() = runTest {
        val vm = viewModel()

        vm.setLanguage(AppLanguage.MALAY)

        assertEquals(listOf(AppLanguage.MALAY), language.applied)
        assertEquals(AppLanguage.MALAY, vm.uiState.value.language)
    }

    @Test
    fun choosingTheLanguageAlreadyInUseDoesNothing() = runTest {
        language.language = AppLanguage.ENGLISH
        val vm = viewModel()

        vm.setLanguage(AppLanguage.ENGLISH)

        assertEquals(emptyList(), language.applied)
    }

    @Test
    fun aChoiceThatCannotBeSavedIsReportedAndTheSavedOneStays() = runTest {
        settings.writeFailure = IOException("No space left on device")
        val vm = viewModel()
        val failures = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.saveFailures.toList(failures) }

        vm.setTheme(ThemeMode.LIGHT)
        vm.setResolution(ResolutionPreset.P720)
        vm.setFrameRate(60)
        vm.setAspect(AspectChoice.R1_1)
        vm.setPhotoDuration(5_000)

        assertEquals(5, failures.size)
        assertEquals(AppSettings(), settings.settings.value)
        assertEquals(ThemeMode.DARK, vm.uiState.value.theme)
    }
}
