package com.frameflow.studio

import android.util.Log
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.storage.StorageRepository
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Housekeeping when the app starts: empty expired trash and leftover temporary files. */
class StartupTasks @Inject constructor(
    private val projects: ProjectRepository,
    private val storage: StorageRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    fun run(): Job = scope.launch {
        attempt("purge trash") { projects.purgeTrash() }
        attempt("clear temporary files") { storage.clearTemporaryFiles() }
    }

    private suspend fun attempt(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Housekeeping can wait for the next start; it must never stop the app from opening.
            Log.w(TAG, "Could not $what", e)
        }
    }

    private companion object {
        const val TAG = "StartupTasks"
    }
}
