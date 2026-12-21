package com.frameflow.studio.core.testing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.data.session.SessionTracker
import com.frameflow.studio.core.datastore.SessionDataSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first

/** A real [SessionTracker] keeping its record in [directory], driven by [scope]. */
class TestSessionTracker(directory: File, private val scope: CoroutineScope) {
    private val source = SessionDataSource(
        PreferenceDataStoreFactory.create(scope = scope) { File(directory, "session.preferences_pb") },
    )

    private val created = lazy { SessionTracker(source, scope) }

    /** Made on first use, when it reads what the previous run left behind, as at app launch. */
    val tracker: SessionTracker by created

    /** Leaves the record a run that ended while [projectId] was open in the editor would leave. */
    suspend fun previousRunEndedInEditor(projectId: String) {
        check(!created.isInitialized()) { "The tracker has already read the previous run" }
        source.setActiveEditorProjectId(projectId)
    }

    /** The project recorded as open in the editor, as the next launch would read it. */
    suspend fun recordedProjectId(): String? = source.activeEditorProjectId.first()
}
