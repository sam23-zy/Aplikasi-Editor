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
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExportException
import com.frameflow.studio.core.media.photo.PhotoSizeOption
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ResolutionPreset.P1080
import com.frameflow.studio.core.model.ResolutionPreset.P1440
import com.frameflow.studio.core.model.ResolutionPreset.P2160
import com.frameflow.studio.core.model.ResolutionPreset.P480
import com.frameflow.studio.core.model.ResolutionPreset.P720
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.core.model.VideoCodec.H264
import com.frameflow.studio.core.model.VideoCodec.H265
import com.frameflow.studio.core.model.setPhotoCutout
import com.frameflow.studio.core.testing.FakeMediaAccess
import com.frameflow.studio.core.testing.testMediaLocator
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

// Robolectric, as the engine fake names the gallery folders, which come from Android.
@RunWith(AndroidJUnit4::class)
class ExportViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val projects = FakeProjectRepository()
    private val access = FakeMediaAccess()
    private val settings = FakeSettingsRepository()
    private val exports = FakeExportController()
    private val engine by lazy { FakeEngine(folder.newFolder("export")) }

    @Test
    fun videoOptionsComeFromTheCatalogAndSettings() = runTest {
        settings.setExportCodec(H265)
        settings.setExportQuality(ExportQuality.HIGHER)
        val id = videoProject()
        val catalog = FakeCatalog(
            mapOf(
                H264 to { rate -> if (rate <= 30) 2160 else 1080 },
                H265 to { _ -> 1080 },
            ),
        )

        val viewModel = viewModel(id, catalog)

        val video = viewModel.uiState.value.video!!
        assertEquals(
            VideoExportSettings(P1080, 30, H265, ExportQuality.HIGHER, 192),
            video.choice,
            "the project's resolution and rate, and the codec and quality from Settings",
        )
        assertEquals(listOf(P480, P720, P1080), video.resolutions, "H.265 makes up to 1080p here")
        assertEquals(listOf(24, 25, 30, 50, 60), video.frameRates)
        assertEquals(listOf(H264, H265), video.codecs)
        assertEquals(ExportRules.AUDIO_KBPS, video.audioKbps)

        viewModel.selectCodec(H264)
        viewModel.selectResolution(P2160)

        val changed = viewModel.uiState.value.video!!
        assertEquals(listOf(P480, P720, P1080, P1440, P2160), changed.resolutions)
        assertEquals(listOf(24, 25, 30), changed.frameRates, "2160p only up to 30 fps")
        assertEquals(listOf(H264), changed.codecs, "H.265 cannot make 2160p")
    }

    @Test
    fun estimateFollowsTheChoices() = runTest {
        val id = projects.createProject(ProjectType.VIDEO, listOf(video("v1"), video("v2", durationUs = 5_000_000)), PROJECT, name = "Trip")
        access.unreadable += "content://media/v2"
        val catalog = FakeCatalog()
        val viewModel = viewModel(id, catalog)

        // 15 s: the offline clip stays in the file as black and silence, so later clips keep their time.
        fun expected(quality: ExportQuality, audioKbps: Int) =
            ExportRules.estimateBytes(15_000_000, ExportRules.videoBitrate(P1080, 30, H264, quality, catalog), audioKbps * 1000)

        assertEquals(expected(ExportQuality.RECOMMENDED, 192), viewModel.uiState.value.video!!.estimatedBytes)

        viewModel.selectQuality(ExportQuality.SMALLER)
        viewModel.selectAudio(320)

        val video = viewModel.uiState.value.video!!
        assertEquals(expected(ExportQuality.SMALLER, 320), video.estimatedBytes)
        assertEquals(ExportQuality.entries.associateWith { ExportRules.videoBitrate(P1080, 30, H264, it, catalog) }, video.bitrates)
    }

    @Test
    fun offlineItemsAreCountedForTheWarning() = runTest {
        val id = projects.createProject(ProjectType.VIDEO, listOf(video("v1"), video("v2"), video("v3")), PROJECT, name = "Trip")
        assertEquals(0, viewModel(id).uiState.value.offlineItems)

        access.unreadable += "content://media/v2"
        access.unreadable += "content://media/v3"

        assertEquals(2, viewModel(id).uiState.value.offlineItems)
    }

    @Test
    fun photoProjectOffersPhotoOptions() = runTest {
        settings.setPhotoFormat(PhotoFormat.WEBP)
        settings.setPhotoQuality(80)
        val id = projects.createProject(ProjectType.PHOTO, listOf(photo("p1")), AppSettings(), name = "Beach")
        val sizes = listOf(
            PhotoSizeOption(PixelSize(6000, 4000), PhotoSizeOption.Kind.ORIGINAL),
            PhotoSizeOption(PixelSize(4096, 2731), PhotoSizeOption.Kind.LONG_SIDE),
            PhotoSizeOption(PixelSize(2048, 1365), PhotoSizeOption.Kind.LONG_SIDE),
        )
        engine.sizes = sizes

        val viewModel = viewModel(id)

        val state = viewModel.uiState.value
        assertNull(state.video)
        assertEquals(PhotoOptions(sizes, sizes[0], PhotoFormat.WEBP, 80), state.photo)

        viewModel.selectPhotoSize(sizes[1])
        viewModel.selectPhotoFormat(PhotoFormat.PNG)
        viewModel.setPhotoQuality(60)
        viewModel.export()

        assertEquals(listOf<ExportJob>(ExportJob.Photo(id, "Beach", PixelSize(4096, 2731), PhotoFormat.PNG, 60)), exports.started)
    }

    @Test
    fun aTransparentCutoutExportsAsPngByDefault() = runTest {
        settings.setPhotoFormat(PhotoFormat.JPEG)
        engine.sizes = listOf(PhotoSizeOption(PixelSize(6000, 4000), PhotoSizeOption.Kind.ORIGINAL))
        val clear = cutoutProject(CutoutBackground.None)
        val filled = cutoutProject(CutoutBackground.Colour(0xFFFFFFFF))

        val transparent = viewModel(clear).uiState.value.photo!!
        assertEquals(PhotoFormat.PNG, transparent.format, "a JPEG would lose the see-through background")
        assertTrue(transparent.transparent)

        val opaque = viewModel(filled).uiState.value.photo!!
        assertEquals(PhotoFormat.JPEG, opaque.format, "with a background the saved default stands")
        assertFalse(opaque.transparent)
    }

    @Test
    fun silentProjectHidesAudio() = runTest {
        val catalog = FakeCatalog()
        val id = projects.createProject(ProjectType.VIDEO, listOf(video("v1", hasAudio = false)), PROJECT, name = "Trip")

        val video = viewModel(id, catalog).uiState.value.video!!

        assertEquals(emptyList(), video.audioKbps)
        val videoBps = ExportRules.videoBitrate(P1080, 30, H264, ExportQuality.RECOMMENDED, catalog)
        assertEquals(ExportRules.estimateBytes(10_000_000, videoBps, 0), video.estimatedBytes)
    }

    @Test
    fun startHandsTheJobToTheManager() = runTest {
        val id = videoProject()
        val viewModel = viewModel(id)

        viewModel.selectFrameRate(24)
        viewModel.export()

        val job = ExportJob.Video(id, "Trip", VideoExportSettings(P1080, 24, H264, ExportQuality.RECOMMENDED, 192))
        assertEquals(listOf<ExportJob>(job), exports.started)
        assertEquals(ExportState.Running(job, 0), viewModel.uiState.value.export)
    }

    @Test
    fun withHardwareEncodingOffOnlySoftwareChoicesAreOfferedAndTheExportUsesThem() = runTest {
        settings.setHardwareEncoding(false)
        val id = videoProject()
        val catalog = FakeCatalog(mapOf(H264 to { _ -> 2160 }), software = FakeCatalog(mapOf(H264 to { _ -> 1080 })))
        val viewModel = viewModel(id, catalog)

        val video = viewModel.uiState.value.video!!
        assertEquals(listOf(P480, P720, P1080), video.resolutions, "the software encoder makes up to 1080p")
        viewModel.export()

        val job = exports.started.single() as ExportJob.Video
        assertTrue(job.settings.softwareEncoders)
    }

    @Test
    fun aRunningExportOrThisProjectsOwnResultIsShown() = runTest {
        val id = videoProject()
        val viewModel = viewModel(id)
        val other = ExportJob.Compress("content://media/other", "other.mp4", SETTINGS)
        val mine = ExportJob.Video(id, "Trip", SETTINGS)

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
    fun leavingDismissesThisProjectsResult() = runTest {
        val id = videoProject()
        val store = ViewModelStore()
        ViewModelProvider.create(store, viewModelFactory { initializer { viewModel(id) } })[ExportViewModel::class]
        exports.state.value = ExportState.Done(ExportJob.Video(id, "Trip", SETTINGS), "content://saved/1", "Movies/FRAMEFLOW", "video/mp4")

        store.clear()

        assertEquals(ExportState.Idle, exports.state.value, "the next Export opens on the choices")
    }

    @Test
    fun whatCannotBeExportedSaysWhy() = runTest {
        val offline = videoProject()
        access.unreadable += "content://media/v1"
        assertEquals(ExportUiState.Status.NOTHING_TO_EXPORT, viewModel(offline).uiState.value.status)

        assertEquals(ExportUiState.Status.UNREADABLE, viewModel("missing").uiState.value.status)

        access.unreadable.clear()
        assertEquals(ExportUiState.Status.NO_ENCODER, viewModel(offline, FakeCatalog(emptyMap())).uiState.value.status)

        val photo = projects.createProject(ProjectType.PHOTO, listOf(photo("p1")), AppSettings(), name = "Beach")
        engine.sizesFailure = PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
        assertEquals(ExportUiState.Status.UNREADABLE, viewModel(photo).uiState.value.status)
    }

    private fun viewModel(id: String, catalog: EncoderCatalog = FakeCatalog()) = ExportViewModel(
        projectId = id,
        projects = projects,
        access = access,
        locator = testMediaLocator(folder.root),
        settings = settings,
        catalog = catalog,
        engine = engine,
        exports = exports,
        io = main.dispatcher,
    )

    private suspend fun cutoutProject(background: CutoutBackground): String {
        val id = projects.createProject(ProjectType.PHOTO, listOf(photo("p1")), AppSettings(), name = "Cut")
        val cut = projects.stored(id)!!.setPhotoCutout(PhotoCutout(OwnedMedia.projectUri("cutout-m1.png"), background), nowMillis = 2)
        projects.put(cut)
        return id
    }

    private suspend fun videoProject(): String =
        projects.createProject(ProjectType.VIDEO, listOf(video("v1")), PROJECT, name = "Trip")

    private fun video(id: String, durationUs: Long = 10_000_000, hasAudio: Boolean = true) = MediaAsset(
        id = id,
        uri = "content://media/$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        durationUs = durationUs,
        width = 1920,
        height = 1080,
        frameRate = 30f,
        hasAudio = hasAudio,
    )

    private fun photo(id: String) = MediaAsset(
        id = id,
        uri = "content://media/$id",
        kind = MediaKind.IMAGE,
        displayName = "$id.jpg",
        width = 6000,
        height = 4000,
    )

    private companion object {
        val PROJECT = AppSettings(defaultResolution = ResolutionPreset.P1080, defaultFrameRate = 30)
        val SETTINGS = VideoExportSettings(P1080, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, 192)
    }
}
