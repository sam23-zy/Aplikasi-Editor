package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.testDocument
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.renamed
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectSessionTest {
    private class FakeStorage : ProjectSessionStorage {
        val saves = mutableListOf<Pair<ProjectDocument, Boolean>>()
        val snapshots = mutableListOf<Pair<ProjectDocument, String>>()
        val snapshotFiles = mutableMapOf<String, ProjectDocument>()

        override suspend fun save(document: ProjectDocument, structural: Boolean) {
            saves += document to structural
        }

        override suspend fun snapshot(document: ProjectDocument, reason: String) {
            snapshots += document to reason
        }

        override suspend fun readSnapshot(fileName: String): ProjectDocument = snapshotFiles.getValue(fileName)
    }

    private val storage = FakeStorage()
    private var now = 10_000L
    private val clock = Clock { now }

    private fun TestScope.session(initial: ProjectDocument = testDocument(), lastSnapshotAt: Long = now) = ProjectSession(
        initial = initial,
        recovered = null,
        scope = backgroundScope,
        closeScope = backgroundScope,
        storage = storage,
        clock = clock,
        lastSnapshotAtMillis = lastSnapshotAt,
    )

    @Test
    fun threeQuickEdits_areSavedOnce() = runTest {
        val session = session()

        session.edit { it.renamed("A", now) }
        advanceTimeBy(100)
        session.edit { it.renamed("B", now) }
        advanceTimeBy(100)
        session.edit { it.renamed("C", now) }
        advanceTimeBy(299 - 200)
        runCurrent()
        assertEquals(0, storage.saves.size)
        assertEquals(SaveState.Pending, session.saveState.value)

        advanceTimeBy(2)
        runCurrent()

        assertEquals(1, storage.saves.size)
        assertEquals("C", storage.saves.single().first.name)
        assertTrue(storage.saves.single().second)
        assertEquals(SaveState.Saved, session.saveState.value)
    }

    @Test
    fun continuousEditorUpdates_doNotPostponeAStructuralSave() = runTest {
        val session = session()

        session.edit { it.renamed("Renamed", now) }
        repeat(10) {
            advanceTimeBy(50)
            session.updateEditorState { state -> state.copy(playheadUs = state.playheadUs + 50_000) }
        }
        runCurrent()

        assertEquals("Renamed", storage.saves.first().first.name)
    }

    @Test
    fun flush_writesImmediately() = runTest {
        val session = session()
        session.edit { it.renamed("Now", now) }

        session.flush()

        assertEquals(listOf("Now"), storage.saves.map { it.first.name })
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, storage.saves.size)
    }

    @Test
    fun editorStateOnly_isSavedAfterOneSecond_withoutSnapshot() = runTest {
        val session = session(lastSnapshotAt = 0)

        session.updateEditorState { it.copy(playheadUs = 2_000_000) }
        advanceTimeBy(999)
        runCurrent()
        assertEquals(0, storage.saves.size)
        advanceTimeBy(2)
        runCurrent()

        assertEquals(1, storage.saves.size)
        assertEquals(false, storage.saves.single().second)
        assertEquals(2_000_000L, storage.saves.single().first.editorState.playheadUs)
        assertTrue(storage.snapshots.isEmpty())
    }

    @Test
    fun structuralEdit_keepsItsTimestamp_editorStateDoesNot() = runTest {
        val session = session()
        now = 50_000
        session.updateEditorState { it.copy(playheadUs = 1) }
        assertEquals(1_000L, session.document.value.updatedAtMillis)

        session.edit { it.appendAssets(listOf(testVideo("v1")), 3_000_000, { "c1" }, nowMillis = 0) }

        assertEquals(50_000L, session.document.value.updatedAtMillis)
    }

    @Test
    fun structuralSave_takesAnAutosaveSnapshotAtMostOncePerMinute() = runTest {
        val session = session(lastSnapshotAt = 0)
        now = 120_000

        session.edit { it.renamed("One", now) }
        session.flush()
        now += 10_000
        session.edit { it.renamed("Two", now) }
        session.flush()

        assertEquals(listOf("One"), storage.snapshots.map { it.first.name })
        assertEquals("autosave", storage.snapshots.single().second)
    }

    @Test
    fun restoreSnapshot_keepsTheCurrentStateAsARestorePoint() = runTest {
        val session = session(testDocument(name = "Current"))
        storage.snapshotFiles["0000000005000-open.json"] = testDocument(id = "other", name = "Earlier")

        session.restoreSnapshot("0000000005000-open.json")

        assertEquals(listOf("Current" to "before-restore"), storage.snapshots.map { it.first.name to it.second })
        assertEquals("Earlier", session.document.value.name)
        assertEquals("p1", session.document.value.id)
        assertEquals("Earlier", storage.saves.last().first.name)
    }

    @Test
    fun close_savesPendingEdits() = runTest {
        val session = session()
        session.edit { it.renamed("Last words", now) }

        session.close()
        session.awaitClosed()

        assertEquals("Last words", storage.saves.single().first.name)
    }
}
