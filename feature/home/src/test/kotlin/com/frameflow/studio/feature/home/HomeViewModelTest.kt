package com.frameflow.studio.feature.home

import app.cash.turbine.test
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeThumbnailGenerator
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestSessionTracker
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val repository = FakeProjectRepository()

    private fun TestScope.eagerScope() =
        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    private fun TestScope.sessions() = TestSessionTracker(tmp.newFolder(), eagerScope())

    private fun TestScope.viewModel(
        sessions: TestSessionTracker = sessions(),
        probe: MediaProbe = FakeMediaProbe(),
    ): HomeViewModel {
        var nextId = 0
        val importer = ImportMediaUseCase(
            probe = probe,
            thumbnails = FakeThumbnailGenerator(),
            repository = repository,
            settings = FakeSettingsRepository(AppSettings()),
            ids = { "id${++nextId}" },
            clock = { 0L },
        )
        return HomeViewModel(repository, sessions.tracker, importer).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }
    }

    @Test
    fun recentListsTheFiveLastEditedProjectsNewestFirst() = runTest {
        (1..7).forEach { repository.put(project("p$it", updatedAt = it * 10L)) }

        val state = viewModel().uiState.value

        assertTrue(state.loaded)
        assertEquals(listOf("p7", "p6", "p5", "p4", "p3"), state.recent.map { it.id })
    }

    @Test
    fun aProjectEditedElsewhereMovesToTheTop() = runTest {
        repository.put(project("p1", updatedAt = 10))
        repository.put(project("p2", updatedAt = 20))
        val viewModel = viewModel()

        repository.put(project("p1", updatedAt = 30))

        assertEquals(listOf("p1", "p2"), viewModel.uiState.value.recent.map { it.id })
    }

    @Test
    fun draftsAreTheProjectsNeverExported() = runTest {
        repository.put(project("p1", updatedAt = 1), exportedAt = 5)
        repository.put(project("p2", updatedAt = 2))
        repository.put(project("p3", updatedAt = 3))

        assertEquals(2, viewModel().uiState.value.draftCount)
    }

    @Test
    fun nothingIsOfferedWhenThePreviousRunClosedTheEditor() = runTest {
        repository.put(project("p1", updatedAt = 1))

        assertNull(viewModel().uiState.value.resume)
    }

    @Test
    fun theProjectLeftOpenByThePreviousRunIsOffered() = runTest {
        repository.put(project("p1", updatedAt = 1))
        repository.put(project("p2", updatedAt = 2))
        val sessions = sessions()
        sessions.previousRunEndedInEditor("p1")

        assertEquals("p1", viewModel(sessions).uiState.value.resume?.id)
    }

    @Test
    fun aProjectThatNoLongerExistsIsNotOffered() = runTest {
        repository.put(project("p1", updatedAt = 1))
        val sessions = sessions()
        sessions.previousRunEndedInEditor("p9")
        val viewModel = viewModel(sessions)

        assertNull(viewModel.uiState.value.resume)

        repository.put(project("p9", updatedAt = 2))
        assertEquals("p9", viewModel.uiState.value.resume?.id)
    }

    @Test
    fun aProjectInTheTrashIsNotOffered() = runTest {
        repository.put(project("p1", updatedAt = 1), deletedAt = 5)
        val sessions = sessions()
        sessions.previousRunEndedInEditor("p1")
        val viewModel = viewModel(sessions)

        assertNull(viewModel.uiState.value.resume)

        repository.restoreFromTrash("p1")
        assertEquals("p1", viewModel.uiState.value.resume?.id)
    }

    @Test
    fun dismissingTheOfferClearsItForGood() = runTest {
        repository.put(project("p1", updatedAt = 1))
        val sessions = sessions()
        sessions.previousRunEndedInEditor("p1")
        val viewModel = viewModel(sessions)

        viewModel.dismissResume()

        assertNull(viewModel.uiState.value.resume)
        assertNull(sessions.recordedProjectId())
    }

    @Test
    fun importedFilesBecomeAVideoProjectOpenedInTheEditor() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.importFiles(listOf("content://docs/a.mp4", "content://docs/b.jpg"))

            val effect = assertIs<HomeEffect.OpenEditor>(awaitItem())
            assertEquals(0, effect.skipped)
            val document = repository.document(effect.projectId)!!
            assertEquals(ProjectType.VIDEO, document.type)
            assertEquals(listOf("content://docs/a.mp4", "content://docs/b.jpg"), document.assets.map { it.uri })
        }
        assertNull(viewModel.uiState.value.importing)
    }

    @Test
    fun filesThatCannotBeReadAreSkippedAndCounted() = runTest {
        val probe = FakeMediaProbe().apply { failing += "content://docs/b.mp4" }
        val viewModel = viewModel(probe = probe)

        viewModel.effects.test {
            viewModel.importFiles(listOf("content://docs/a.mp4", "content://docs/b.mp4"))

            val effect = assertIs<HomeEffect.OpenEditor>(awaitItem())
            assertEquals(1, effect.skipped)
            assertEquals(listOf("content://docs/a.mp4"), repository.document(effect.projectId)!!.assets.map { it.uri })
        }
    }

    @Test
    fun whenNoFileCanBeReadNoProjectIsCreated() = runTest {
        val probe = FakeMediaProbe().apply { failing += "content://docs/a.mp4" }
        val viewModel = viewModel(probe = probe)

        viewModel.effects.test {
            viewModel.importFiles(listOf("content://docs/a.mp4"))

            assertEquals(HomeEffect.ShowMessage(HomeMessage.NothingImported), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty())
    }

    @Test
    fun aProjectThatCannotBeSavedIsReported() = runTest {
        repository.createFailure = IOException("No space left on device")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.importFiles(listOf("content://docs/a.mp4"))

            assertEquals(HomeEffect.ShowMessage(HomeMessage.ImportFailed), awaitItem())
        }
        assertNull(viewModel.uiState.value.importing)
    }

    @Test
    fun pickingNothingDoesNothing() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.importFiles(emptyList())

            expectNoEvents()
        }
        assertNull(viewModel.uiState.value.importing)
    }

    @Test
    fun progressShowsWhileFilesAreReadAndCancellingCreatesNothing() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slowProbe = object : MediaProbe {
            private val inner = FakeMediaProbe()

            override suspend fun probe(uri: String, hint: DeviceMedia?): Result<MediaAsset> {
                gate.await()
                return inner.probe(uri, hint)
            }
        }
        val viewModel = viewModel(probe = slowProbe)

        viewModel.effects.test {
            viewModel.importFiles(listOf("content://docs/a.mp4", "content://docs/b.mp4"))
            assertEquals(ImportProgress(done = 0, total = 2), viewModel.uiState.value.importing)

            viewModel.cancelImport()
            gate.complete(Unit)

            assertNull(viewModel.uiState.value.importing)
            expectNoEvents()
        }
        assertTrue(repository.entries.value.isEmpty())
    }

    private fun project(id: String, updatedAt: Long) = ProjectDocument(
        id = id,
        name = "Project $id",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        createdAtMillis = updatedAt,
        updatedAtMillis = updatedAt,
    )
}
