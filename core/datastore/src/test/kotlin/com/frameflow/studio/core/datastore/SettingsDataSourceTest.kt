package com.frameflow.studio.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDataSourceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.dataStore(file: File, job: Job): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)) { file }

    @Test
    fun defaults_areDarkFullHdThirtyFpsAutoThreeSeconds() = runTest {
        val job = Job()
        val source = SettingsDataSource(dataStore(File(tmp.root, "settings.preferences_pb"), job))

        assertEquals(
            AppSettings(
                themeMode = ThemeMode.DARK,
                defaultResolution = ResolutionPreset.P1080,
                defaultFrameRate = 30,
                defaultAspect = AspectChoice.AUTO,
                photoDurationMs = 3_000,
            ),
            source.settings.first(),
        )
        job.cancelAndJoin()
    }

    @Test
    fun changes_persistAcrossANewDataSource() = runTest {
        val file = File(tmp.root, "settings.preferences_pb")
        val firstJob = Job()
        val first = SettingsDataSource(dataStore(file, firstJob))
        first.setTheme(ThemeMode.LIGHT)
        first.setDefaultResolution(ResolutionPreset.P720)
        first.setDefaultFrameRate(60)
        first.setDefaultAspect(AspectChoice.R16_9)
        first.setPhotoDurationMs(5_000)
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val second = SettingsDataSource(dataStore(file, secondJob))

        assertEquals(
            AppSettings(ThemeMode.LIGHT, ResolutionPreset.P720, 60, AspectChoice.R16_9, 5_000),
            second.settings.first(),
        )
        secondJob.cancelAndJoin()
    }
}
