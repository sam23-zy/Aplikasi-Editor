package com.frameflow.studio.core.data.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.frameflow.studio.core.datastore.SessionDataSource
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SessionTrackerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.store(job: Job): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)) {
            File(tmp.root, "session.preferences_pb")
        }

    private fun TestScope.source(job: Job) = SessionDataSource(store(job))

    /** [stored] on storage with no space left: what it holds can be read, but nothing can be written. */
    private class FullStorage(private val stored: DataStore<Preferences>) : DataStore<Preferences> {
        var failedWrites = 0

        override val data: Flow<Preferences> get() = stored.data

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            failedWrites++
            throw IOException("No space left on device")
        }
    }

    @Test
    fun projectLeftOpenByThePreviousRun_isOfferedForResume() = runTest {
        val previousRun = Job()
        source(previousRun).setActiveEditorProjectId("p1")
        previousRun.cancelAndJoin()

        val job = Job()
        val tracker = SessionTracker(source(job), CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job))

        assertEquals("p1", tracker.pendingResume.first { it != null })
        job.cancelAndJoin()
    }

    @Test
    fun openingAProject_clearsTheResumeOffer_andCleanCloseLeavesNothing() = runTest {
        val previousRun = Job()
        source(previousRun).setActiveEditorProjectId("p1")
        previousRun.cancelAndJoin()

        val job = Job()
        val source = source(job)
        val tracker = SessionTracker(source, CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job))
        tracker.onEditorOpened("p2")

        assertNull(tracker.pendingResume.value)
        assertEquals("p2", source.activeEditorProjectId.first())
        tracker.onEditorClosed()
        assertNull(source.activeEditorProjectId.first())
        job.cancelAndJoin()
    }

    @Test
    fun dismiss_forgetsTheOffer() = runTest {
        val previousRun = Job()
        source(previousRun).setActiveEditorProjectId("p1")
        previousRun.cancelAndJoin()

        val job = Job()
        val source = source(job)
        val tracker = SessionTracker(source, CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job))
        tracker.pendingResume.first { it != null }

        tracker.dismissResume()

        assertNull(tracker.pendingResume.value)
        assertNull(source.activeEditorProjectId.first())
        job.cancelAndJoin()
    }

    @Test
    fun aMarkerThatCannotBeSaved_doesNotStopEditing() = runTest {
        val previousRun = Job()
        source(previousRun).setActiveEditorProjectId("p1")
        previousRun.cancelAndJoin()

        val job = Job()
        val storage = FullStorage(store(job))
        val tracker = SessionTracker(SessionDataSource(storage), CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job))
        assertEquals("p1", tracker.pendingResume.first { it != null })

        tracker.onEditorOpened("p2")
        assertNull(tracker.pendingResume.value)
        tracker.onEditorClosed()
        tracker.dismissResume()

        assertEquals(3, storage.failedWrites)
        job.cancelAndJoin()
    }
}
