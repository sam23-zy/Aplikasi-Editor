package com.frameflow.studio.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SessionDataSourceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun activeEditorProject_roundTripsAndClears() = runTest {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)) {
            File(tmp.root, "session.preferences_pb")
        }
        val source = SessionDataSource(store)

        assertNull(source.activeEditorProjectId.first())
        source.setActiveEditorProjectId("p1")
        assertEquals("p1", source.activeEditorProjectId.first())
        source.setActiveEditorProjectId(null)
        assertNull(source.activeEditorProjectId.first())
        job.cancelAndJoin()
    }
}
