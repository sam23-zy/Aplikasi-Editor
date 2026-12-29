package com.frameflow.studio.feature.export

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ResolutionPreset.P1080
import com.frameflow.studio.core.model.ResolutionPreset.P480
import com.frameflow.studio.core.model.ResolutionPreset.P720
import com.frameflow.studio.core.model.VideoCodec.H264
import com.frameflow.studio.core.model.VideoCodec.H265
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Robolectric, as a finished export names the gallery folders, which come from Android.
@RunWith(AndroidJUnit4::class)
class CompressViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val probe = FakeMediaProbe()
    private val settings = FakeSettingsRepository()
    private val exports = FakeExportController()

    @Test
    fun optionsNeverExceedTheSource() = runTest {
        source(width = 1280, height = 720)

        val state = viewModel().uiState.value

        assertEquals(CompressUiState.Status.READY, state.status)
        assertEquals(SourceVideo("Holiday.mp4", 1280, 720, 60_000_000, 120_000_000, 16_000_000), state.video)
        val options = state.options!!
        assertEquals(listOf(P480, P720), options.resolutions, "never above the video's own 720p")
        assertEquals(P720, options.choice.resolution, "it starts at the video's own size")
        assertEquals(30, options.choice.frameRate, "and keeps every frame")
        assertEquals(listOf(H264), options.codecs)
    }

    @Test
    fun aPortraitOrTurnedVideoIsMeasuredByItsShortSide() = runTest {
        source(width = 1920, height = 1080, rotationDegrees = 90)

        assertEquals(listOf(P480, P720, P1080), viewModel().uiState.value.options!!.resolutions)
    }

    @Test
    fun everyFrameIsKept() = runTest {
        for ((rate, expected) in listOf(29.97f to 30, 23.976f to 24, 25f to 25, 59.94f to 60, 120f to 60, 15f to 24)) {
            source(frameRate = rate)
            assertEquals(expected, viewModel().uiState.value.options!!.choice.frameRate, "$rate fps")
        }
        source(frameRate = null)
        assertEquals(30, viewModel().uiState.value.options!!.choice.frameRate, "unknown: 30")
    }

    @Test
    fun theCodecFromSettingsComesFirst() = runTest {
        settings.setExportCodec(H265)
        settings.setExportQuality(ExportQuality.SMALLER)
        source(width = 1920, height = 1080)

        val options = viewModel(FakeCatalog(mapOf(H264 to { _ -> 2160 }, H265 to { _ -> 1080 }))).uiState.value.options!!

        assertEquals(H265, options.choice.codec)
        assertEquals(ExportQuality.SMALLER, options.choice.quality)
        assertEquals(listOf(H264, H265), options.codecs)
    }

    @Test
    fun estimateComparesWithTheOriginal() = runTest {
        // A 1080p minute of 120 MB: 16 Mbit/s, above Recommended's 10.
        source(width = 1920, height = 1080)
        val viewModel = viewModel()

        assertEquals(120_000_000, viewModel.uiState.value.video!!.sizeBytes)
        assertEquals(ExportRules.estimateBytes(60_000_000, 10_000_000, 128_000), viewModel.uiState.value.options!!.estimatedBytes)

        viewModel.selectResolution(P720)
        viewModel.selectQuality(ExportQuality.SMALLER)

        assertEquals(ExportRules.estimateBytes(60_000_000, 3_000_000, 128_000), viewModel.uiState.value.options!!.estimatedBytes)
    }

    @Test
    fun neverLargerThanTheOriginal() = runTest {
        // A 1080p minute of 30 MB: 4 Mbit/s with its sound, below every quality's bitrate.
        source(width = 1920, height = 1080, sizeBytes = 30_000_000)

        val options = viewModel().uiState.value.options!!

        val cap = 4_000_000 - 128_000
        assertEquals(cap, options.choice.maxVideoBps)
        assertEquals(ExportQuality.entries.associateWith { cap }, options.bitrates)
        assertTrue(options.estimatedBytes <= 30_000_000, "${options.estimatedBytes}")
    }

    @Test
    fun aSilentVideoGetsNoSound() = runTest {
        source(hasAudio = false)

        val options = viewModel().uiState.value.options!!

        assertEquals(ExportRules.estimateBytes(60_000_000, 5_000_000, 0), options.estimatedBytes)
        assertEquals(16_000_000, options.choice.maxVideoBps, "no sound to leave room for")
    }

    @Test
    fun startSavesAsCompressed() = runTest {
        source()
        val viewModel = viewModel()
        viewModel.selectQuality(ExportQuality.SMALLER)

        viewModel.compress()

        val job = assertIs<ExportJob.Compress>(exports.started.single())
        assertEquals(URI, job.uri)
        assertEquals("Holiday.mp4", job.title)
        assertEquals(viewModel.uiState.value.options!!.choice, job.settings)
        assertEquals("Holiday compressed.mp4", ExportRules.compressedName(job.title))
        assertEquals(ExportState.Running(job, 0), viewModel.uiState.value.export)
    }

    @Test
    fun withHardwareEncodingOffTheCompressUsesTheSoftwareEncoders() = runTest {
        settings.setHardwareEncoding(false)
        source(width = 1920, height = 1080)
        val catalog = FakeCatalog(mapOf(H264 to { _ -> 2160 }), software = FakeCatalog(mapOf(H264 to { _ -> 720 })))
        val viewModel = viewModel(catalog)

        assertEquals(listOf(P480, P720), viewModel.uiState.value.options!!.resolutions, "the software encoder makes up to 720p")
        viewModel.compress()

        val job = assertIs<ExportJob.Compress>(exports.started.single())
        assertTrue(job.settings.softwareEncoders)
        assertEquals(P720, job.settings.resolution)
    }

    @Test
    fun unreadableVideoSaysSo() = runTest {
        probe.failing += URI
        assertEquals(CompressUiState.Status.UNREADABLE, viewModel().uiState.value.status)

        probe.failing.clear()
        source(durationUs = 0)
        assertEquals(CompressUiState.Status.UNREADABLE, viewModel().uiState.value.status, "no length")

        probe.assets[URI] = probe.assets.getValue(URI).copy(kind = MediaKind.IMAGE, durationUs = 0)
        assertEquals(CompressUiState.Status.UNREADABLE, viewModel().uiState.value.status, "a photo")
    }

    @Test
    fun whatCannotBeCompressedSaysWhy() = runTest {
        source(width = 640, height = 360)
        assertEquals(CompressUiState.Status.TOO_SMALL, viewModel().uiState.value.status, "already below 480p")

        source()
        assertEquals(CompressUiState.Status.NO_ENCODER, viewModel(FakeCatalog(emptyMap())).uiState.value.status)
    }

    @Test
    fun aRunningExportOrThisVideosResultIsShown() = runTest {
        source()
        val viewModel = viewModel()
        val other = ExportJob.Video("p1", "Trip", SETTINGS)
        val mine = ExportJob.Compress(URI, "Holiday.mp4", SETTINGS)

        exports.state.value = ExportState.Running(other, 10)
        assertEquals(ExportState.Running(other, 10), viewModel.uiState.value.export, "one export at a time: the screen shows it")

        exports.state.value = ExportState.Done(other, "content://saved/1", "Movies/FRAMEFLOW", "video/mp4")
        assertEquals(ExportState.Idle, viewModel.uiState.value.export, "another job's result is not this screen's")

        exports.state.value = ExportState.Failed(mine, ExportFailure.Reason.NO_SPACE)
        assertEquals(ExportState.Failed(mine, ExportFailure.Reason.NO_SPACE), viewModel.uiState.value.export)

        viewModel.retry()
        assertEquals(listOf<ExportJob>(mine), exports.started, "Try again runs the same export")
    }

    @Test
    fun leavingDismissesThisVideosResult() = runTest {
        source()
        val store = ViewModelStore()
        ViewModelProvider.create(store, viewModelFactory { initializer { viewModel() } })[CompressViewModel::class]
        exports.state.value = ExportState.Done(ExportJob.Compress(URI, "Holiday.mp4", SETTINGS), "content://saved/1", "Movies/FRAMEFLOW", "video/mp4")

        store.clear()

        assertEquals(ExportState.Idle, exports.state.value)
    }

    private fun viewModel(catalog: EncoderCatalog = FakeCatalog()) = CompressViewModel(URI, probe, settings, catalog, exports)

    /** A minute of video at [URI], 120 MB by default. */
    private fun source(
        width: Int = 1280,
        height: Int = 720,
        rotationDegrees: Int = 0,
        durationUs: Long = 60_000_000,
        sizeBytes: Long = 120_000_000,
        frameRate: Float? = 30f,
        hasAudio: Boolean = true,
    ) {
        probe.assets[URI] = MediaAsset(
            id = "a1",
            uri = URI,
            kind = MediaKind.VIDEO,
            displayName = "Holiday.mp4",
            mimeType = "video/mp4",
            durationUs = durationUs,
            width = width,
            height = height,
            rotationDegrees = rotationDegrees,
            frameRate = frameRate,
            hasAudio = hasAudio,
            sizeBytes = sizeBytes,
        )
    }

    private companion object {
        const val URI = "content://media/external/video/media/7"
        val SETTINGS = VideoExportSettings(P720, 30, H264, ExportQuality.RECOMMENDED, 128)
    }
}
