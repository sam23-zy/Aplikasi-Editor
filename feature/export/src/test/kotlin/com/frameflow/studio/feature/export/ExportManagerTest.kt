package com.frameflow.studio.feature.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExportException
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.core.testing.FakeMediaAccess
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import java.io.File
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

// Robolectric, for the gallery folders' names, which come from Android.
@RunWith(AndroidJUnit4::class)
class ExportManagerTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val repository = FakeProjectRepository()
    private val access = FakeMediaAccess()
    private val probe = FakeMediaProbe()
    private val service = FakeServiceStarter()
    private val engine by lazy { FakeEngine(folder.newFolder("export")) }
    private val manager by lazy {
        ExportManager(
            projects = repository,
            access = access,
            probe = probe,
            catalog = Catalog,
            engine = engine,
            service = service,
            clock = Clock { NOW },
            io = main.dispatcher,
        )
    }

    @Test
    fun videoJobRunsSavesAndCleansUp() = runTest {
        val job = ExportJob.Video(videoProject(), "Trip", SETTINGS)

        assertTrue(manager.start(job))
        assertEquals(ExportState.Running(job, 0), manager.state.value)
        engine.progress.send(0)
        engine.progress.send(50)
        assertEquals(ExportState.Running(job, 50), manager.state.value)
        engine.progress.send(100)
        assertEquals(ExportState.Running(job, 100), manager.state.value)
        engine.progress.close()

        assertEquals(ExportState.Done(job, "content://saved/1", "Movies/FRAMEFLOW", "video/mp4"), manager.state.value)
        val saved = engine.saved.single()
        assertEquals("rendered", saved.content, "the gallery gets the finished render")
        assertEquals(ExportRules.fileName("Trip", NOW, ZoneId.systemDefault(), "mp4"), saved.displayName)
        assertEquals(SavedKind.VIDEO, saved.kind)
        assertEquals(SETTINGS, engine.videos.single().settings)
        assertFalse(engine.outputs.single().exists(), "the render in app storage is deleted")
    }

    @Test
    fun startWhileRunningIsRefused() = runTest {
        val id = videoProject()
        val first = ExportJob.Video(id, "Trip", SETTINGS)

        assertTrue(manager.start(first))
        assertFalse(manager.start(ExportJob.Video(id, "Trip", SETTINGS.copy(resolution = ResolutionPreset.P720))))

        assertEquals(ExportState.Running(first, 0), manager.state.value)
        assertEquals(1, engine.videos.size)
    }

    @Test
    fun cancelReturnsToIdleAndDeletesTheTemporaryFile() = runTest {
        val job = ExportJob.Video(videoProject(), "Trip", SETTINGS)
        manager.start(job)
        engine.progress.send(10)
        val output = engine.outputs.single()
        assertTrue(output.exists())

        manager.cancel()

        assertEquals(ExportState.Idle, manager.state.value)
        assertFalse(output.exists())
        assertTrue(engine.saved.isEmpty())
        assertTrue(manager.start(job), "a new export can start straight away")
        assertEquals(ExportState.Running(job, 0), manager.state.value)
    }

    @Test
    fun failureDeletesTheTemporaryFile() = runTest {
        engine.videoFailure = ExportFailure(ExportFailure.Reason.MEDIA_MISSING)
        val job = ExportJob.Video(videoProject(), "Trip", SETTINGS)

        manager.start(job)

        assertEquals(ExportState.Failed(job, ExportFailure.Reason.MEDIA_MISSING), manager.state.value)
        assertFalse(engine.outputs.single().exists())
        assertTrue(engine.saved.isEmpty())
        manager.dismiss()
        assertEquals(ExportState.Idle, manager.state.value)
    }

    @Test
    fun aSaveFailureLeavesNoFile() = runTest {
        engine.saveFailure = ExportFailure(ExportFailure.Reason.NO_SPACE)
        val job = ExportJob.Video(videoProject(), "Trip", SETTINGS)

        manager.start(job)
        engine.progress.close()

        assertEquals(ExportState.Failed(job, ExportFailure.Reason.NO_SPACE), manager.state.value)
        assertFalse(engine.outputs.single().exists())
    }

    @Test
    fun noSpaceFailsBeforeRendering() = runTest {
        engine.room = false
        val job = ExportJob.Video(videoProject(), "Trip", SETTINGS)

        manager.start(job)

        assertEquals(ExportState.Failed(job, ExportFailure.Reason.NO_SPACE), manager.state.value)
        assertTrue(engine.videos.isEmpty())
        assertEquals(0, service.starts)
        val videoBps = ExportRules.videoBitrate(ResolutionPreset.P1080, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, Catalog)
        assertEquals(ExportRules.estimateBytes(10_000_000, videoBps, 192_000), engine.askedBytes, "video and sound for the whole length")
    }

    @Test
    fun offlineClipsAreLeftOut() = runTest {
        val id = repository.createProject(ProjectType.VIDEO, listOf(video("v1"), video("v2")), AppSettings(), name = "Trip")
        access.unreadable += "content://media/v2"

        manager.start(ExportJob.Video(id, "Trip", SETTINGS))

        assertEquals(setOf("v2"), engine.videos.single().offline)
    }

    @Test
    fun theOpenProjectsEditsAreExported() = runTest {
        val id = videoProject()
        val session = repository.openSession(id, backgroundScope)
        session.edit { it.copy(name = "Edited") }

        manager.start(ExportJob.Video(id, "Edited", SETTINGS))
        engine.progress.close()

        assertEquals("Edited", engine.videos.single().document.name)
        assertEquals(ExportRules.fileName("Edited", NOW, ZoneId.systemDefault(), "mp4"), engine.saved.single().displayName)
    }

    @Test
    fun aMissingProjectFails() = runTest {
        val job = ExportJob.Video("gone", "Trip", SETTINGS)

        manager.start(job)

        assertEquals(ExportState.Failed(job, ExportFailure.Reason.MEDIA_MISSING), manager.state.value)
        assertEquals(0, service.starts)
    }

    @Test
    fun photoJobUsesThePhotoExporter() = runTest {
        val id = repository.createProject(ProjectType.PHOTO, listOf(photo("i1")), AppSettings(), name = "Beach")
        val job = ExportJob.Photo(id, "Beach", PixelSize(2048, 1536), PhotoFormat.WEBP, 80)

        assertTrue(manager.start(job))

        val render = engine.photos.single()
        assertEquals(PhotoSpec.of(repository.stored(id)!!), render.spec)
        assertEquals(PixelSize(2048, 1536), render.size)
        assertEquals(PhotoFormat.WEBP, render.format)
        assertEquals(80, render.quality)
        assertEquals(ExportState.Done(job, "content://saved/1", "Pictures/FRAMEFLOW", "image/webp"), manager.state.value)
        val saved = engine.saved.single()
        assertEquals(SavedKind.PHOTO, saved.kind)
        assertEquals(ExportRules.fileName("Beach", NOW, ZoneId.systemDefault(), "webp"), saved.displayName)
        assertFalse(engine.outputs.single().exists())
        assertTrue(engine.videos.isEmpty())
    }

    @Test
    fun photoFailuresKeepTheirReason() = runTest {
        val id = repository.createProject(ProjectType.PHOTO, listOf(photo("i1")), AppSettings(), name = "Beach")
        val job = ExportJob.Photo(id, "Beach", PixelSize(2048, 1536), PhotoFormat.JPEG, 92)
        val expected = mapOf(
            PhotoExportException.Reason.MEDIA_MISSING to ExportFailure.Reason.MEDIA_MISSING,
            PhotoExportException.Reason.TOO_LARGE to ExportFailure.Reason.UNKNOWN,
            PhotoExportException.Reason.ENCODE to ExportFailure.Reason.ENCODER,
        )

        for ((photoReason, reason) in expected) {
            engine.photoFailure = PhotoExportException(photoReason)
            manager.start(job)
            assertEquals(ExportState.Failed(job, reason), manager.state.value, "$photoReason")
            manager.dismiss()
        }
        assertTrue(engine.outputs.none { it.exists() })
    }

    @Test
    fun compressRendersTheWholeVideoAtItsOwnShape() = runTest {
        val job = ExportJob.Compress("content://media/clip.mp4", "clip.mp4", SETTINGS.copy(resolution = ResolutionPreset.P720))

        manager.start(job)
        engine.progress.close()

        val render = engine.videos.single()
        val asset = render.document.assets.single()
        assertEquals("content://media/clip.mp4", asset.uri)
        val clip = render.document.timeline.mainTrack!!.clips.single()
        assertEquals(0L, clip.sourceStartUs)
        assertEquals(asset.durationUs, clip.sourceEndUs)
        assertEquals(AspectRatio(16, 9), render.document.canvas.aspectRatio, "the video's own shape, so nothing is cropped or bordered")
        assertEquals(emptySet(), render.offline)
        assertEquals("clip compressed.mp4", engine.saved.single().displayName)
        assertEquals(ExportState.Done(job, "content://saved/1", "Movies/FRAMEFLOW", "video/mp4"), manager.state.value)
        assertTrue(repository.entries.value.isEmpty(), "no project is created")
    }

    @Test
    fun anUnreadableVideoToCompressFails() = runTest {
        probe.failing += "content://media/clip.mp4"
        val job = ExportJob.Compress("content://media/clip.mp4", "clip.mp4", SETTINGS)

        manager.start(job)

        assertEquals(ExportState.Failed(job, ExportFailure.Reason.MEDIA_MISSING), manager.state.value)
        assertTrue(engine.videos.isEmpty())
    }

    @Test
    fun serviceStartsOncePerJob() = runTest {
        val job = ExportJob.Video(videoProject(), "Trip", SETTINGS)

        manager.start(job)
        manager.start(job)
        assertEquals(1, service.starts)
        engine.progress.close()
        manager.dismiss()
        manager.start(job)

        assertEquals(2, service.starts)
    }

    private suspend fun videoProject(): String =
        repository.createProject(ProjectType.VIDEO, listOf(video("v1")), AppSettings(), name = "Trip")

    private fun video(id: String) = MediaAsset(
        id = id,
        uri = "content://media/$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        durationUs = 10_000_000,
        width = 1920,
        height = 1080,
        frameRate = 30f,
        hasAudio = true,
    )

    private fun photo(id: String) = MediaAsset(
        id = id,
        uri = "content://media/$id",
        kind = MediaKind.IMAGE,
        displayName = "$id.jpg",
        width = 4000,
        height = 3000,
    )

    private companion object {
        const val NOW = 1_766_400_000_000L
        val SETTINGS = VideoExportSettings(ResolutionPreset.P1080, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, 192)
    }
}

private object Catalog : EncoderCatalog {
    override fun has(codec: VideoCodec): Boolean = codec == VideoCodec.H264

    override fun supports(codec: VideoCodec, width: Int, height: Int, frameRate: Int): Boolean = codec == VideoCodec.H264

    override fun bitrateRange(codec: VideoCodec): IntRange = 100_000..100_000_000
}

private class FakeServiceStarter : ExportServiceStarter {
    var starts = 0

    override fun start() {
        starts++
    }
}

/** Renders by writing "rendered" into the output; a video then reports what the test sends to [progress]. */
private class FakeEngine(private val dir: File) : ExportEngine {
    data class VideoRender(val document: ProjectDocument, val offline: Set<String>, val settings: VideoExportSettings)

    data class PhotoRender(val spec: PhotoSpec, val size: PixelSize, val format: PhotoFormat, val quality: Int)

    data class Saved(val content: String, val displayName: String, val mimeType: String, val kind: SavedKind)

    var room = true
    var askedBytes: Long? = null
    var videoFailure: Exception? = null
    var photoFailure: Exception? = null
    var saveFailure: Exception? = null
    val videos = mutableListOf<VideoRender>()
    val photos = mutableListOf<PhotoRender>()
    val outputs = mutableListOf<File>()
    val saved = mutableListOf<Saved>()
    private val channels = mutableListOf<Channel<Int>>()

    /** The running video render's progress; closing it finishes the render. */
    val progress: Channel<Int> get() = channels.last()

    override fun workDir(): File = dir

    override fun hasRoomFor(dir: File, bytes: Long): Boolean {
        askedBytes = bytes
        return room
    }

    override fun renderVideo(document: ProjectDocument, offlineAssetIds: Set<String>, settings: VideoExportSettings, output: File): Flow<Int> = flow {
        videos += VideoRender(document, offlineAssetIds, settings)
        outputs += output
        output.writeText("rendered")
        videoFailure?.let { throw it }
        val channel = Channel<Int>(Channel.UNLIMITED).also { channels += it }
        emitAll(channel)
    }

    override suspend fun renderPhoto(spec: PhotoSpec, size: PixelSize, format: PhotoFormat, quality: Int, output: File) {
        photos += PhotoRender(spec, size, format, quality)
        outputs += output
        output.writeText("rendered")
        photoFailure?.let { throw it }
    }

    override suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String {
        saveFailure?.let { throw it }
        saved += Saved(file.readText(), displayName, mimeType, kind)
        return "content://saved/${saved.size}"
    }

    override fun folderName(kind: SavedKind): String = when (kind) {
        SavedKind.VIDEO -> "Movies/FRAMEFLOW"
        SavedKind.PHOTO -> "Pictures/FRAMEFLOW"
    }
}
