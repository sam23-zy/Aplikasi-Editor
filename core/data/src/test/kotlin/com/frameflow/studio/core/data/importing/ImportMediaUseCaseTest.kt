package com.frameflow.studio.core.data.importing

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.project.DefaultProjectRepository
import com.frameflow.studio.core.data.project.ProjectDocumentStore
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.data.testImage
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.database.FrameflowDatabase
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.media.thumbnail.ProjectThumbnailGenerator
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.VideoCodec
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ImportMediaUseCaseTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        FrameflowDatabase::class.java,
    ).allowMainThreadQueries().build()

    private var nextId = 0
    private val probe = FakeProbe()
    private val thumbnails = FakeThumbnails()

    @After
    fun close() = db.close()

    @Test
    fun itemThatCannotBeReadIsSkippedAndTheRestBecomeTheProject() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 2_000_000))
        probe.fails("u2")
        probe.succeeds("u3", testImage("a3"))

        val result = useCase.createProject(ProjectType.VIDEO, items("u1", "u2", "u3"))

        assertEquals(2, result.imported)
        assertEquals(1, result.skipped)
        val projectId = assertNotNull(result.projectId)
        val session = repository.openSession(projectId, backgroundScope)
        assertEquals(listOf("a1", "a3"), session.document.value.assets.map { it.id })
        assertEquals(2, session.document.value.clipCount)
    }

    @Test
    fun whenNothingCanBeReadNoProjectIsCreated() = runTest {
        val (useCase, repository) = setUp()
        probe.fails("u1")
        probe.fails("u2")

        val result = useCase.createProject(ProjectType.VIDEO, items("u1", "u2"))

        assertNull(result.projectId)
        assertEquals(0, result.imported)
        assertEquals(2, result.skipped)
        assertTrue(db.projectDao().getAll().isEmpty())
        assertTrue(repository.observeProjects().first().isEmpty())
        assertTrue(thumbnails.generatedFor.isEmpty())
    }

    @Test
    fun thumbnailComesFromTheFirstImportedItem() = runTest {
        val (useCase, repository) = setUp()
        probe.fails("u1")
        probe.succeeds("u2", testImage("a2"))
        probe.succeeds("u3", testVideo("a3"))

        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1", "u2", "u3")).projectId)

        assertEquals(listOf("a2"), thumbnails.generatedFor.map { it.id })
        assertNotNull(repository.observeSummary(projectId).first()?.thumbnailPath)
    }

    @Test
    fun clipsFollowTheSelectionOrderEvenWhenProbesFinishOutOfOrder() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1"), delayMs = 300)
        probe.succeeds("u2", testVideo("a2"), delayMs = 100)
        probe.succeeds("u3", testVideo("a3"), delayMs = 200)

        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1", "u2", "u3")).projectId)

        val clips = repository.openSession(projectId, backgroundScope).document.value.timeline.mainTrack!!.clips
        assertEquals(listOf("a1", "a2", "a3"), clips.map { it.assetId })
    }

    @Test
    fun progressCountsEveryItemUpToTheTotal() = runTest {
        val (useCase, _) = setUp()
        probe.succeeds("u1", testVideo("a1"))
        probe.fails("u2")
        probe.succeeds("u3", testImage("a3"))
        val reports = mutableListOf<Pair<Int, Int>>()

        useCase.createProject(ProjectType.VIDEO, items("u1", "u2", "u3")) { done, total -> reports += done to total }

        assertEquals(0 to 3, reports.first())
        assertEquals(3 to 3, reports.last())
        assertEquals(reports.map { it.first }.sorted(), reports.map { it.first })
    }

    @Test
    fun addingToAProjectAppendsClipsAfterTheExistingOnes() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1"))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("u2", testImage("a2"))
        probe.fails("u3")

        val result = useCase.addToProject(session, items("u2", "u3"))

        assertEquals(projectId, result.projectId)
        assertEquals(1, result.imported)
        assertEquals(1, result.skipped)
        assertEquals(listOf("a1", "a2"), session.document.value.timeline.mainTrack!!.clips.map { it.assetId })
    }

    @Test
    fun addingMediaThatIsAlreadyInTheProjectReusesItsAsset() = runTest {
        val (useCase, repository) = setUp()
        val original = testVideo("a1")
        probe.succeeds("u1", original)
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("again", testVideo("other-id", uri = original.uri))

        useCase.addToProject(session, items("again"))

        val document = session.document.value
        assertEquals(listOf("a1"), document.assets.map { it.id })
        assertEquals(listOf("a1", "a1"), document.timeline.mainTrack!!.clips.map { it.assetId })
    }

    @Test
    fun addLayers_addsOneLayerPerReadablePhoto() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("p", testImage("base"))
        val projectId = assertNotNull(useCase.createProject(ProjectType.PHOTO, items("p")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("logo", testImage("logo"))
        probe.fails("broken")

        val result = useCase.addLayers(session, items("logo", "broken"))

        assertEquals(projectId, result.projectId)
        assertEquals(1, result.imported)
        assertEquals(1, result.skipped)
        val document = session.document.value
        assertEquals(listOf("logo"), document.photo.layers.map { it.assetId })
        assertEquals(listOf("base", "logo"), document.assets.map { it.id })
        assertTrue(document.timeline.clips.size <= 1, "layers are not clips")
    }

    @Test
    fun addLayers_leavesOutVideos_reusesKnownPhotos_andStopsAtTheLimit() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("p", testImage("base"))
        val projectId = assertNotNull(useCase.createProject(ProjectType.PHOTO, items("p")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("clip", testVideo("clip"))
        probe.succeeds("again", testImage("other-id", uri = testImage("base").uri))

        val first = useCase.addLayers(session, items("clip", "again"))

        assertEquals(1, first.imported)
        assertEquals(1, first.skipped)
        assertEquals(listOf("base"), session.document.value.assets.map { it.id })
        assertEquals(listOf("base"), session.document.value.photo.layers.map { it.assetId })

        val many = (1..ImageLayer.MAX_LAYERS).map { "l$it" }
        many.forEach { probe.succeeds(it, testImage(it)) }
        val second = useCase.addLayers(session, items(*many.toTypedArray()))

        assertEquals(ImageLayer.MAX_LAYERS - 1, second.imported)
        assertEquals(1, second.skipped)
        assertEquals(ImageLayer.MAX_LAYERS, session.document.value.photo.layers.size)
    }

    @Test
    fun relinkPointsTheAssetAtTheNewMediaAndKeepsItsId() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 5_000_000))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("moved", testVideo("new", durationUs = 5_000_000, uri = "content://media/external/video/media/99"))

        val result = useCase.relink(session, assetId = "a1", item = ImportItem("moved"))

        assertEquals(1, result.imported)
        val asset = session.document.value.asset("a1")!!
        assertEquals("content://media/external/video/media/99", asset.uri)
    }

    @Test
    fun relinkWithADifferentKindIsRejected() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1"))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        val before = session.document.value
        probe.succeeds("photo", testImage("p"))

        val result = useCase.relink(session, assetId = "a1", item = ImportItem("photo"))

        assertEquals(0, result.imported)
        assertEquals(1, result.skipped)
        assertEquals(before.assets, session.document.value.assets)
    }

    @Test
    fun addOverlay_putsItAtTheGivenTime() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 10_000_000))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("logo", testImage("p1"))

        val result = useCase.addOverlay(session, ImportItem("logo"), atUs = 2_000_000)

        assertEquals(OverlayAdd.ADDED, result)
        val document = session.document.value
        val overlay = document.timeline.tracks.single { it.kind == TrackKind.OVERLAY }.clips.single()
        assertEquals("p1", overlay.assetId)
        assertEquals(2_000_000L, overlay.startUs)
        assertEquals(listOf("a1", "p1"), document.assets.map { it.id })
    }

    @Test
    fun addOverlay_reportsUnreadableMedia() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 10_000_000))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        val before = session.document.value
        probe.fails("broken")

        val result = useCase.addOverlay(session, ImportItem("broken"), atUs = 0)

        assertEquals(OverlayAdd.UNREADABLE, result)
        assertEquals(before.timeline, session.document.value.timeline)
        assertEquals(before.assets, session.document.value.assets)
    }

    @Test
    fun addOverlay_reportsNoRoom() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 10_000_000))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        probe.succeeds("logo", testImage("p1"))
        repeat(3) { assertEquals(OverlayAdd.ADDED, useCase.addOverlay(session, ImportItem("logo"), atUs = 0)) }
        val before = session.document.value

        val result = useCase.addOverlay(session, ImportItem("logo"), atUs = 1_000_000)

        assertEquals(OverlayAdd.NO_ROOM, result)
        assertEquals(before.timeline, session.document.value.timeline)
    }

    @Test
    fun replaceClipKeepsTheClipsLength() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 5_000_000))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        val clip = session.document.value.timeline.mainTrack!!.clips.single()
        probe.succeeds("longer", testVideo("a2", durationUs = 9_000_000))

        val result = useCase.replaceClip(session, clip.id, ImportItem("longer"))

        assertEquals(ReplaceResult.REPLACED, result)
        val document = session.document.value
        val replaced = document.timeline.mainTrack!!.clips.single()
        assertEquals(clip.id, replaced.id)
        assertEquals("a2", replaced.assetId)
        assertEquals(clip.durationUs, replaced.durationUs)
        assertEquals(listOf("a2"), document.assets.map { it.id }, "the old media leaves the project")
    }

    @Test
    fun replaceClipOfAnUnreadableFile() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1"))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        val before = session.document.value
        probe.fails("broken")

        val result = useCase.replaceClip(session, before.timeline.mainTrack!!.clips.single().id, ImportItem("broken"))

        assertEquals(ReplaceResult.UNREADABLE, result)
        assertEquals(before, session.document.value)
    }

    @Test
    fun replaceClipTooShort() = runTest {
        val (useCase, repository) = setUp()
        probe.succeeds("u1", testVideo("a1", durationUs = 5_000_000))
        val projectId = assertNotNull(useCase.createProject(ProjectType.VIDEO, items("u1")).projectId)
        val session = repository.openSession(projectId, backgroundScope)
        val before = session.document.value
        // Even at a quarter speed, one second cannot fill five.
        probe.succeeds("short", testVideo("a2", durationUs = 1_000_000))

        val result = useCase.replaceClip(session, before.timeline.mainTrack!!.clips.single().id, ImportItem("short"))

        assertEquals(ReplaceResult.TOO_SHORT, result)
        assertEquals(before, session.document.value)
    }

    private fun items(vararg uris: String) = uris.map { ImportItem(it) }

    @Test
    fun generatedProjectGetsAThumbnail() = runTest {
        val (useCase, repository) = setUp()
        val photo = testImage("i1")
        val video = testVideo("v1", durationUs = 8_000_000)
        val main = Track(
            id = "main",
            kind = TrackKind.MAIN,
            clips = listOf(
                Clip("c1", "v1", startUs = 0, sourceStartUs = 2_500_000, sourceEndUs = 4_000_000),
                Clip("c2", "i1", startUs = 0, sourceStartUs = 0, sourceEndUs = 2_000_000),
            ),
        ).packed()
        val generated = ProjectDocument(
            id = "draft",
            name = "Trip",
            type = ProjectType.VIDEO,
            canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(photo, video),
            timeline = Timeline(listOf(main)),
            createdAtMillis = 5,
            updatedAtMillis = 5,
        )

        val projectId = useCase.saveGenerated(generated)

        assertEquals(listOf("v1" to 2_500_000L), thumbnails.generated.map { (asset, atUs) -> asset.id to atUs }, "the first clip's own frame")
        assertNotNull(repository.observeSummary(projectId).first()?.thumbnailPath)
        assertEquals(main, repository.document(projectId).timeline.mainTrack)
    }

    private fun TestScope.setUp(): Pair<ImportMediaUseCase, DefaultProjectRepository> {
        val repository = DefaultProjectRepository(
            context = ApplicationProvider.getApplicationContext(),
            dao = db.projectDao(),
            store = ProjectDocumentStore(tmp.newFolder("projects")),
            clock = Clock { 1_000_000 },
            ids = IdGenerator { "id${++nextId}" },
            io = UnconfinedTestDispatcher(testScheduler),
            appScope = backgroundScope,
        )
        val useCase = ImportMediaUseCase(
            probe = probe,
            thumbnails = thumbnails,
            repository = repository,
            settings = FakeSettings(),
            ids = IdGenerator { "clip${++nextId}" },
            clock = Clock { 2_000_000 },
        )
        return useCase to repository
    }

    private class FakeProbe : MediaProbe {
        private val answers = mutableMapOf<String, Pair<Result<MediaAsset>, Long>>()

        fun succeeds(uri: String, asset: MediaAsset, delayMs: Long = 0) {
            answers[uri] = Result.success(asset) to delayMs
        }

        fun fails(uri: String) {
            answers[uri] = Result.failure<MediaAsset>(IOException("unreadable $uri")) to 0L
        }

        override suspend fun probe(uri: String, hint: DeviceMedia?): Result<MediaAsset> {
            val (result, delayMs) = answers.getValue(uri)
            if (delayMs > 0) delay(delayMs)
            return result
        }
    }

    private class FakeThumbnails : ProjectThumbnailGenerator {
        val generated = mutableListOf<Pair<MediaAsset, Long>>()
        val generatedFor: List<MediaAsset> get() = generated.map { it.first }

        override suspend fun generate(asset: MediaAsset, atUs: Long, maxSizePx: Int): ByteArray {
            generated += asset to atUs
            return byteArrayOf(1, 2, 3)
        }
    }

    private class FakeSettings : SettingsRepository {
        override val settings: Flow<AppSettings> = flowOf(AppSettings())

        override suspend fun setTheme(mode: ThemeMode) = Unit

        override suspend fun setDefaultResolution(resolution: ResolutionPreset) = Unit

        override suspend fun setDefaultFrameRate(fps: Int) = Unit

        override suspend fun setDefaultAspect(aspect: AspectChoice) = Unit

        override suspend fun setPhotoDurationMs(durationMs: Long) = Unit

        override suspend fun setExportCodec(codec: VideoCodec) = Unit

        override suspend fun setExportQuality(quality: ExportQuality) = Unit

        override suspend fun setPhotoFormat(format: PhotoFormat) = Unit

        override suspend fun setPhotoQuality(quality: Int) = Unit

        override suspend fun setHardwareEncoding(on: Boolean) = Unit
    }
}
