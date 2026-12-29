package com.frameflow.studio.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.VideoCodec
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    @Test
    fun exportDefaults() = runTest {
        val job = Job()
        val settings = SettingsDataSource(dataStore(File(tmp.root, "settings.preferences_pb"), job)).settings.first()

        assertEquals(VideoCodec.H264, settings.exportCodec)
        assertEquals(ExportQuality.RECOMMENDED, settings.exportQuality)
        assertEquals(PhotoFormat.JPEG, settings.photoFormat)
        assertEquals(92, settings.photoQuality)
        assertEquals(listOf(70, 80, 92, 100), AppSettings.PHOTO_QUALITIES)
        job.cancelAndJoin()
    }

    @Test
    fun exportChoicesPersist() = runTest {
        val file = File(tmp.root, "settings.preferences_pb")
        val firstJob = Job()
        val first = SettingsDataSource(dataStore(file, firstJob))
        first.setExportCodec(VideoCodec.H265)
        first.setExportQuality(ExportQuality.HIGHER)
        first.setPhotoFormat(PhotoFormat.WEBP)
        first.setPhotoQuality(80)
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val read = SettingsDataSource(dataStore(file, secondJob)).settings.first()

        assertEquals(VideoCodec.H265, read.exportCodec)
        assertEquals(ExportQuality.HIGHER, read.exportQuality)
        assertEquals(PhotoFormat.WEBP, read.photoFormat)
        assertEquals(80, read.photoQuality)
        assertEquals(AppSettings().copy(exportCodec = VideoCodec.H265, exportQuality = ExportQuality.HIGHER, photoFormat = PhotoFormat.WEBP, photoQuality = 80), read)
        secondJob.cancelAndJoin()
    }

    @Test
    fun hardwareEncodingDefaultsOnAndIsSaved() = runTest {
        val file = File(tmp.root, "settings.preferences_pb")
        val firstJob = Job()
        val first = SettingsDataSource(dataStore(file, firstJob))
        assertEquals(true, first.settings.first().hardwareEncoding)
        first.setHardwareEncoding(false)
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val read = SettingsDataSource(dataStore(file, secondJob)).settings.first()

        assertEquals(false, read.hardwareEncoding)
        assertEquals(AppSettings().copy(hardwareEncoding = false), read)
        secondJob.cancelAndJoin()
    }

    @Test
    fun badStoredValuesFallBack() = runTest {
        val job = Job()
        val store = dataStore(File(tmp.root, "settings.preferences_pb"), job)
        store.edit {
            it[stringPreferencesKey("export_codec")] = "AV1"
            it[stringPreferencesKey("export_quality")] = "BEST"
            it[stringPreferencesKey("photo_format")] = "HEIC"
            it[intPreferencesKey("photo_quality")] = 55
        }

        val read = SettingsDataSource(store).settings.first()

        assertEquals(AppSettings(), read)
        job.cancelAndJoin()
    }

    @Test
    fun aPhotoQualityNotOnTheListIsRefused() = runTest {
        val job = Job()
        val source = SettingsDataSource(dataStore(File(tmp.root, "settings.preferences_pb"), job))

        assertFailsWith<IllegalArgumentException> { source.setPhotoQuality(55) }
        assertEquals(92, source.settings.first().photoQuality)
        job.cancelAndJoin()
    }
}
