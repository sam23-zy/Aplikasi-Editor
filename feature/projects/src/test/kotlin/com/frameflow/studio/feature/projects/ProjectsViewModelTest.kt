package com.frameflow.studio.feature.projects

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.frameflow.studio.core.data.project.ProjectFileCodec
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectFilter
import com.frameflow.studio.core.model.ProjectSort
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.testing.FakeDocumentStreams
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.feature.projects.navigation.ProjectsRoute
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val repository = FakeProjectRepository()
    private val documents = FakeDocumentStreams()

    private fun TestScope.viewModel(
        filter: ProjectFilter = ProjectFilter.ALL,
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = ProjectsViewModel(ProjectsRoute(filter), savedState, repository, documents).also { viewModel ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun ProjectsViewModel.names() = uiState.value.projects.map { it.name }

    private fun put(
        id: String,
        name: String,
        type: ProjectType = ProjectType.VIDEO,
        updatedAt: Long = 1,
        exportedAt: Long? = null,
        deletedAt: Long? = null,
    ) = repository.put(
        ProjectDocument(
            id = id,
            name = name,
            type = type,
            canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
            createdAtMillis = updatedAt,
            updatedAtMillis = updatedAt,
        ),
        deletedAt = deletedAt,
        exportedAt = exportedAt,
    )

    @Test
    fun searchMatchesAnyPartOfTheNameIgnoringCase() = runTest {
        put("p1", "Bali Trip")
        put("p2", "Wedding")
        val viewModel = viewModel()

        viewModel.setQuery("trip")

        assertEquals(listOf("Bali Trip"), viewModel.names())
    }

    @Test
    fun searchIgnoresSpacesAroundTheText() = runTest {
        put("p1", "Bali Trip")
        put("p2", "Wedding")
        val viewModel = viewModel()

        viewModel.setQuery(" trip ")

        assertEquals(listOf("Bali Trip"), viewModel.names())
    }

    @Test
    fun thePhotoFilterShowsOnlyPhotoProjects() = runTest {
        put("p1", "Trip")
        put("p2", "Portrait", type = ProjectType.PHOTO)
        val viewModel = viewModel()

        viewModel.setFilter(ProjectFilter.PHOTO)

        assertEquals(listOf("Portrait"), viewModel.names())
    }

    @Test
    fun theDraftsFilterShowsProjectsNeverExported() = runTest {
        put("p1", "Exported", exportedAt = 5)
        put("p2", "Draft")
        val viewModel = viewModel()

        viewModel.setFilter(ProjectFilter.DRAFTS)

        assertEquals(listOf("Draft"), viewModel.names())
    }

    @Test
    fun projectsAreListedLastEditedFirstUntilAnotherSortIsChosen() = runTest {
        put("p1", "beta", updatedAt = 10)
        put("p2", "Alpha", updatedAt = 30)
        put("p3", "Charlie", updatedAt = 20)
        val viewModel = viewModel()

        assertEquals(listOf("Alpha", "Charlie", "beta"), viewModel.names())

        viewModel.setSort(ProjectSort.NAME)

        assertEquals(listOf("Alpha", "beta", "Charlie"), viewModel.names())
    }

    @Test
    fun createdSortsNewestFirstAndDurationLongestFirst() {
        val short = summary("a", createdAt = 30, durationUs = 1_000_000)
        val long = summary("b", createdAt = 10, durationUs = 9_000_000)
        val middle = summary("c", createdAt = 20, durationUs = 5_000_000)
        val all = listOf(short, long, middle)

        assertEquals(listOf("a", "c", "b"), all.query("", ProjectFilter.ALL, ProjectSort.CREATED).map { it.id })
        assertEquals(listOf("b", "c", "a"), all.query("", ProjectFilter.ALL, ProjectSort.DURATION).map { it.id })
    }

    @Test
    fun theRouteChoosesTheStartingFilter() = runTest {
        put("p1", "Exported", exportedAt = 5)
        put("p2", "Draft")

        val viewModel = viewModel(filter = ProjectFilter.DRAFTS)

        assertEquals(ProjectFilter.DRAFTS, viewModel.uiState.value.filter)
        assertEquals(listOf("Draft"), viewModel.names())
    }

    @Test
    fun searchFilterAndSortSurviveTheAppBeingRecreated() = runTest {
        val savedState = SavedStateHandle()
        viewModel(savedState = savedState).apply {
            setQuery("trip")
            setFilter(ProjectFilter.VIDEO)
            setSort(ProjectSort.NAME)
        }

        val state = viewModel(savedState = savedState).uiState.value

        assertEquals("trip", state.query)
        assertEquals(ProjectFilter.VIDEO, state.filter)
        assertEquals(ProjectSort.NAME, state.sort)
    }

    @Test
    fun searchWithNoMatchesHidesTheCount() = runTest {
        put("p1", "Trip")
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.showsCount, "the count shows the list")

        viewModel.setQuery("zzz")
        assertFalse(viewModel.uiState.value.showsCount, "a search matching nothing shows no count")

        viewModel.setQuery("")
        assertTrue(viewModel.uiState.value.showsCount, "clearing the search brings the count back")
    }

    @Test
    fun clearingSearchAndFilterShowsEverythingAgain() = runTest {
        put("p1", "Trip")
        put("p2", "Portrait", type = ProjectType.PHOTO)
        val viewModel = viewModel()
        viewModel.setQuery("zzz")
        viewModel.setFilter(ProjectFilter.PHOTO)

        viewModel.clearSearchAndFilter()

        assertEquals(setOf("Trip", "Portrait"), viewModel.names().toSet())
        assertEquals(2, viewModel.uiState.value.totalCount)
    }

    @Test
    fun deleteMovesToRecentlyDeletedAndUndoBringsItBack() = runTest {
        put("p1", "Trip")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.delete("p1")

            assertEquals(ProjectsEffect.MovedToTrash("p1", "Trip"), awaitItem())
            assertTrue(viewModel.names().isEmpty())
            assertEquals(1, viewModel.uiState.value.trashCount)

            viewModel.undoDelete("p1")

            assertEquals(listOf("Trip"), viewModel.names())
            assertEquals(0, viewModel.uiState.value.trashCount)
        }
    }

    @Test
    fun renameKeepsTheNewNameAndIgnoresABlankOne() = runTest {
        put("p1", "Trip")
        val viewModel = viewModel()

        viewModel.rename("p1", "  Bali  ")
        viewModel.rename("p1", "   ")

        assertEquals(listOf("Bali"), viewModel.names())
    }

    @Test
    fun duplicateAddsACopyAndSaysSo() = runTest {
        put("p1", "Trip")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.duplicate("p1")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.Duplicated), awaitItem())
        }
        assertEquals(setOf("Trip", "Trip (copy)"), viewModel.names().toSet())
    }

    @Test
    fun aProjectThatIsGoneCannotBeDuplicated() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.duplicate("p9")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.ProjectUnavailable), awaitItem())
        }
    }

    @Test
    fun exportAsksWhereToSaveThenWritesTheProjectFileThere() = runTest {
        put("p1", "Bali: Trip")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.requestExport("p1")
            assertEquals(ProjectsEffect.RequestExport("p1", "Bali_ Trip.ffproj"), awaitItem())

            viewModel.onExportTarget("content://docs/out.ffproj")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.Exported), awaitItem())
        }
        val written = ProjectFileCodec.decode(documents.text("content://docs/out.ffproj")!!)
        assertEquals("Bali: Trip", written.name)
        assertEquals(false, viewModel.uiState.value.working)
    }

    @Test
    fun aCancelledExportWritesNothing() = runTest {
        put("p1", "Trip")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.requestExport("p1")
            awaitItem()

            viewModel.onExportTarget(null)
            // A late or repeated answer from the picker has nothing left to export.
            viewModel.onExportTarget("content://docs/late.ffproj")

            expectNoEvents()
        }
        assertTrue(documents.files.isEmpty())
    }

    @Test
    fun anExportShowsAsWorkingUntilItEnds() = runTest {
        put("p1", "Trip")
        val viewModel = viewModel()
        val slowProvider = CompletableDeferred<Unit>()
        documents.gate = slowProvider
        viewModel.requestExport("p1")

        viewModel.onExportTarget("content://docs/out.ffproj")
        assertTrue(viewModel.uiState.value.working)

        slowProvider.complete(Unit)
        assertEquals(false, viewModel.uiState.value.working)
    }

    @Test
    fun anExportThatCannotBeWrittenIsReported() = runTest {
        put("p1", "Trip")
        documents.unavailable += "content://docs/out.ffproj"
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.requestExport("p1")
            awaitItem()
            viewModel.onExportTarget("content://docs/out.ffproj")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.ExportFailed), awaitItem())
        }
    }

    @Test
    fun failedExportDeletesTheHalfWrittenFile() = runTest {
        put("p1", "Trip")
        documents.brokenWrites += "content://docs/out.ffproj"
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.requestExport("p1")
            awaitItem()
            viewModel.onExportTarget("content://docs/out.ffproj")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.ExportFailed), awaitItem())
        }
        assertEquals(listOf("content://docs/out.ffproj"), documents.deleted)
        assertTrue(documents.files.isEmpty())
    }

    @Test
    fun failedExportThatCannotDeleteSaysTheFileMayBeIncomplete() = runTest {
        put("p1", "Trip")
        documents.brokenWrites += "content://docs/out.ffproj"
        documents.refuseDelete = true
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.requestExport("p1")
            awaitItem()
            viewModel.onExportTarget("content://docs/out.ffproj")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.ExportFailedPartial), awaitItem())
        }
    }

    @Test
    fun anExportStillLandsAfterTheAppWasRecreatedWhileThePickerWasOpen() = runTest {
        put("p1", "Trip")
        val savedState = SavedStateHandle()
        viewModel(savedState = savedState).requestExport("p1")

        val recreated = viewModel(savedState = savedState)
        recreated.onExportTarget("content://docs/out.ffproj")

        assertEquals("Trip", ProjectFileCodec.decode(documents.text("content://docs/out.ffproj")!!).name)
    }

    @Test
    fun importingAProjectFileAddsItAndOpensIt() = runTest {
        put("p1", "Trip")
        documents.files["content://docs/in.ffproj"] =
            ProjectFileCodec.encode(repository.stored("p1")!!.copy(name = "From another phone"), 5).toByteArray()
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.requestImport()
            assertEquals(ProjectsEffect.RequestImport, awaitItem())

            viewModel.onImportSource("content://docs/in.ffproj")

            val opened = assertIs<ProjectsEffect.OpenEditor>(awaitItem())
            assertEquals("From another phone", repository.stored(opened.projectId)!!.name)
        }
        assertTrue("From another phone" in viewModel.names())
    }

    @Test
    fun aFileThatIsNotAProjectIsTurnedAway() = runTest {
        documents.files["content://docs/notes.txt"] = "shopping list".toByteArray()
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onImportSource("content://docs/notes.txt")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.NotAProjectFile), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty())
    }

    @Test
    fun importingADamagedFileSaysDamaged() = runTest {
        val document = ProjectDocument(
            id = "p9",
            name = "Cut short",
            type = ProjectType.VIDEO,
            canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        val exported = ProjectFileCodec.encode(document, exportedAtMillis = 9_000).encodeToByteArray()
        documents.files["content://docs/cut.ffproj"] = exported.copyOf(exported.size / 2)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onImportSource("content://docs/cut.ffproj")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.DamagedProjectFile), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty())
    }

    @Test
    fun aFileThatCannotBeReadIsReported() = runTest {
        documents.unavailable += "content://docs/in.ffproj"
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onImportSource("content://docs/in.ffproj")

            assertEquals(ProjectsEffect.ShowMessage(ProjectsMessage.ImportFailed), awaitItem())
        }
    }

    @Test
    fun aCancelledImportDoesNothing() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onImportSource(null)

            expectNoEvents()
        }
        assertNull(repository.entries.value.values.firstOrNull())
    }

    private fun summary(id: String, createdAt: Long, durationUs: Long) = ProjectSummary(
        id = id,
        name = id,
        type = ProjectType.VIDEO,
        createdAtMillis = createdAt,
        updatedAtMillis = 1,
        lastOpenedAtMillis = null,
        durationUs = durationUs,
        aspectRatio = AspectRatio.Portrait9x16,
        clipCount = 1,
        thumbnailPath = null,
        exportedAtMillis = null,
        deletedAtMillis = null,
    )
}
