package com.frameflow.studio.feature.projects

import app.cash.turbine.test
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrashViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val day = 24L * 60 * 60 * 1_000
    private val repository = FakeProjectRepository(now = 100 * day)

    private fun TestScope.viewModel() = TrashViewModel(repository, Clock { repository.now }).also { viewModel ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun put(id: String, name: String, deletedAt: Long?) = repository.put(
        ProjectDocument(
            id = id,
            name = name,
            type = ProjectType.VIDEO,
            canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
            createdAtMillis = 1,
            updatedAtMillis = 1,
        ),
        deletedAt = deletedAt,
    )

    @Test
    fun deletedProjectsAreListedNewestFirstWithTheDaysTheyHaveLeft() = runTest {
        put("p1", "Three days ago", deletedAt = repository.now - 3 * day)
        put("p2", "Half a day left", deletedAt = repository.now - 29 * day - day / 2)
        put("p3", "Overdue", deletedAt = repository.now - 31 * day)
        put("p4", "Not deleted", deletedAt = null)

        val items = viewModel().uiState.value.items

        assertEquals(listOf("p1", "p2", "p3"), items.map { it.project.id })
        assertEquals(listOf(27, 1, 0), items.map { it.daysLeft })
    }

    @Test
    fun restoreBringsTheProjectBackAndSaysSo() = runTest {
        put("p1", "Trip", deletedAt = repository.now - day)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.restore("p1")

            assertEquals(TrashEffect.Restored("Trip"), awaitItem())
        }
        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertEquals(null, repository.entries.value.getValue("p1").deletedAt)
    }

    @Test
    fun deleteForeverRemovesTheProjectForGood() = runTest {
        put("p1", "Trip", deletedAt = repository.now - day)
        put("p2", "Wedding", deletedAt = repository.now - day)
        val viewModel = viewModel()

        viewModel.deleteForever("p1")

        assertEquals(listOf("p2"), viewModel.uiState.value.items.map { it.project.id })
        assertEquals(setOf("p2"), repository.entries.value.keys)
    }

    @Test
    fun emptyingRemovesEveryDeletedProjectAndKeepsTheRest() = runTest {
        put("p1", "Trip", deletedAt = repository.now - day)
        put("p2", "Wedding", deletedAt = repository.now - 2 * day)
        put("p3", "Kept", deletedAt = null)
        val viewModel = viewModel()

        viewModel.emptyTrash()

        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertEquals(setOf("p3"), repository.entries.value.keys)
    }
}
