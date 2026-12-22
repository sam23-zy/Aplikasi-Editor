package com.frameflow.studio.core.data.session

import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.datastore.SessionDataSource
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Detects that the app last stopped while a project was open in the editor
 * (crash, force-close, or the system ending the app) and offers to resume it.
 */
@Singleton
class SessionTracker @Inject constructor(
    private val source: SessionDataSource,
    @ApplicationScope scope: CoroutineScope,
) {
    private val _pendingResume = MutableStateFlow<String?>(null)

    /** The project to offer for resuming, if the previous run ended inside the editor. */
    val pendingResume: StateFlow<String?> = _pendingResume.asStateFlow()

    private val previousRun: Deferred<Unit> = scope.async {
        _pendingResume.value = source.activeEditorProjectId.first()
    }

    suspend fun onEditorOpened(id: String) {
        previousRun.await()
        _pendingResume.value = null
        record(id)
    }

    suspend fun onEditorClosed() {
        previousRun.await()
        record(null)
    }

    suspend fun dismissResume() {
        previousRun.await()
        _pendingResume.value = null
        record(null)
    }

    /**
     * Saves which project is open. When that fails (storage full), editing goes on: the worst
     * outcome is a resume offer that is not needed, or none after a crash.
     */
    private suspend fun record(id: String?) {
        try {
            source.setActiveEditorProjectId(id)
        } catch (_: IOException) {
            // Nothing to do: the marker is only a hint for the next launch.
        }
    }
}
