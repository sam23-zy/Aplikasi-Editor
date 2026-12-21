package com.frameflow.studio.core.testing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.data.session.SessionTracker
import com.frameflow.studio.core.datastore.SessionDataSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first

/** A real [SessionTracker] keeping its record in [directory], driven by [scope]. */
class TestSessionTracker(directory: File, scope: CoroutineScope) {
    private val source = SessionDataSource(
        PreferenceDataStoreFactory.create(scope = scope) { File(directory, "session.preferences_pb") },
    )

    val tracker = SessionTracker(source, scope)

    /** The project recorded as open in the editor, as the next launch would read it. */
    suspend fun recordedProjectId(): String? = source.activeEditorProjectId.first()
}
