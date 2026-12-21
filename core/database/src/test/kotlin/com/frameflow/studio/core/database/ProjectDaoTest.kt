package com.frameflow.studio.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.model.ProjectType
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        FrameflowDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val dao = db.projectDao()

    @After
    fun close() = db.close()

    private fun entity(id: String, updatedAt: Long = 1_000, deletedAt: Long? = null) = ProjectEntity(
        id = id,
        name = "Project $id",
        type = ProjectType.VIDEO,
        createdAt = 1_000,
        updatedAt = updatedAt,
        lastOpenedAt = null,
        durationUs = 5_000_000,
        aspectWidth = 9,
        aspectHeight = 16,
        clipCount = 1,
        thumbnailPath = null,
        exportedAt = null,
        deletedAt = deletedAt,
    )

    @Test
    fun trashedProject_movesFromActiveToDeleted() = runTest {
        dao.upsert(entity("a", updatedAt = 1_000))
        dao.upsert(entity("b", updatedAt = 2_000))

        dao.moveToTrash("a", at = 5_000)

        dao.observeActive().test { assertEquals(listOf("b"), awaitItem().map { it.id }) }
        dao.observeDeleted().test { assertEquals(listOf("a"), awaitItem().map { it.id }) }
        assertEquals(5_000L, dao.get("a")?.deletedAt)
    }

    @Test
    fun activeProjects_areNewestFirst() = runTest {
        dao.upsert(entity("old", updatedAt = 1_000))
        dao.upsert(entity("new", updatedAt = 3_000))

        dao.observeActive().test { assertEquals(listOf("new", "old"), awaitItem().map { it.id }) }
    }

    @Test
    fun restore_bringsProjectBack() = runTest {
        dao.upsert(entity("a", deletedAt = 5_000))

        dao.restore("a")

        assertNull(dao.get("a")?.deletedAt)
    }

    @Test
    fun getDeletedBefore_returnsOnlyOlderTrash() = runTest {
        dao.upsert(entity("ancient", deletedAt = 1_000))
        dao.upsert(entity("recent", deletedAt = 9_000))
        dao.upsert(entity("active"))

        assertEquals(listOf("ancient"), dao.getDeletedBefore(cutoff = 5_000).map { it.id })
    }

    @Test
    fun renameAndMarkOpened_updateTheRow() = runTest {
        dao.upsert(entity("a"))

        dao.rename("a", "Holiday", at = 7_000)
        dao.markOpened("a", at = 8_000)

        val row = dao.get("a")!!
        assertEquals("Holiday", row.name)
        assertEquals(7_000L, row.updatedAt)
        assertEquals(8_000L, row.lastOpenedAt)
    }

    @Test
    fun delete_removesTheRow() = runTest {
        dao.upsert(entity("a"))

        dao.delete("a")

        assertNull(dao.get("a"))
    }
}
