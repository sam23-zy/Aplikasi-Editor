package com.frameflow.studio

import android.util.Log
import com.frameflow.studio.core.ai.autoedit.AutoEditCache
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudResumer
import com.frameflow.studio.core.ai.cloud.generate.VideoMaker
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.storage.StorageRepository
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Housekeeping when the app starts: list again any project whose index row was lost, empty expired
 * trash, delete project media nothing names any more, clear leftover temporary files, sweep AI Auto Edit's
 * leftover inputs and day-old answers, remove cloud results older than 7 days, and bring back the
 * cloud jobs that were waiting when the app closed.
 */
class StartupTasks @Inject constructor(
    private val projects: ProjectRepository,
    private val storage: StorageRepository,
    private val autoEditCache: AutoEditCache,
    private val jobs: CloudJobs,
    private val videoMaker: VideoMaker,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    fun run(): Job = scope.launch {
        // First, so that a project found again is purged and swept like the others.
        attempt("rebuild project index") { projects.rebuildIndex() }
        attempt("purge trash") { projects.purgeTrash() }
        attempt("sweep project media") { projects.sweepMedia() }
        attempt("clear temporary files") { storage.clearTemporaryFiles() }
        attempt("sweep Auto Edit files") { autoEditCache.sweep() }
        attempt("sweep AI results") { jobs.sweep() }
        attempt("restore cloud jobs") {
            // A video's operation goes on at Google while the app is closed: it is checked again.
            jobs.restore(mapOf(CloudJobKind.VIDEO to CloudResumer { work, record -> videoMaker.resume(work, record) }))
        }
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
