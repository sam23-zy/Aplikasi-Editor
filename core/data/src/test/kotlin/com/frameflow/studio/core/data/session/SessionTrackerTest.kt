package com.frameflow.studio.core.data.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.datastore.SessionDataSource
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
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

    private fun TestScope.source(job: Job) = SessionDataSource(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)) {
            File(tmp.root, "session.preferences_pb")
        },
    )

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
}
