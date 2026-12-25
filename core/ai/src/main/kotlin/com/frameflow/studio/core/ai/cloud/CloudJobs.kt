package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The app-wide runner for cloud requests. A job runs in the app's scope, so leaving the screen
 * that started it never cancels a paid request; returning shows its progress. A finished file
 * waits in [CloudResults] (and is remembered across restarts) until it is saved, used or swept;
 * an operation saved with [CloudWork.remember] is checked again after a restart.
 */
@Singleton
class CloudJobs @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val results: CloudResults,
    private val store: CloudJobStore,
    private val gate: CloudGate,
    private val ids: IdGenerator,
    private val clock: Clock,
) {
    private val state = MutableStateFlow<List<CloudJob>>(emptyList())
    val jobs: StateFlow<List<CloudJob>> = state.asStateFlow()

    /** Guards [records] and every write to [store]. */
    private val mutex = Mutex()
    private val records = LinkedHashMap<String, CloudJobRecord>()
    private var loaded = false
    private val active = ConcurrentHashMap<String, Active>()

    private class Active {
        lateinit var job: Job

        @Volatile
        var cancelled = false
        private val made = Collections.synchronizedList(mutableListOf<File>())

        fun add(file: File) {
            made += file
        }

        fun files(): List<File> = synchronized(made) { made.toList() }
    }

    /** The job for [key], if there is one. */
    fun job(key: String): Flow<CloudJob?> = jobs.map { list -> list.firstOrNull { it.key == key } }.distinctUntilChanged()

    suspend fun start(
        key: String,
        kind: CloudJobKind,
        provider: AiProviderId,
        projectId: String? = null,
        baseAssetId: String? = null,
        title: String = "",
        note: String? = null,
        work: suspend CloudWork.() -> CloudOutcome<CloudOutput>,
    ): CloudStart {
        if (isRunning(key)) return CloudStart.Busy
        gate.refusal(provider, counts = true)?.let { return CloudStart.Blocked(it) }
        val job = CloudJob(ids.newId(), key, kind, provider, projectId, baseAssetId, title, note, clock.nowMillis(), CloudJobState.Running(null))
        mutex.withLock {
            ensureLoaded()
            if (isRunning(key)) return CloudStart.Busy
            state.value.filter { it.key == key }.forEach(::forget)
            persist()
            launch(job, work)
        }
        return CloudStart.Started(job.id)
    }

    /** Stops waiting for job [id]: its files are deleted and it reads as cancelled. */
    fun cancel(id: String) {
        val running = active[id] ?: return
        running.cancelled = true
        running.job.cancel()
    }

    /** Forgets finished job [id], deleting its file unless [keepFile] (the file was saved or used). */
    suspend fun dismiss(id: String, keepFile: Boolean = false) {
        mutex.withLock {
            ensureLoaded()
            val job = state.value.firstOrNull { it.id == id } ?: return
            if (job.state is CloudJobState.Running) return
            if (keepFile) {
                records.remove(id)
                state.update { list -> list.filterNot { it.id == id } }
            } else {
                forget(job)
            }
            persist()
        }
    }

    /**
     * After a start of the app: finished files that still exist come back as done; an operation
     * with no file goes to the [resumers] for its kind; anything else is dropped.
     */
    suspend fun restore(resumers: Map<CloudJobKind, CloudResumer>) {
        mutex.withLock {
            ensureLoaded()
            val known = state.value.map { it.id }.toSet()
            for (record in records.values.toList()) {
                if (record.id in known) continue
                val file = record.fileName?.takeIf(::isPlainName)?.let { File(results.dir, it) }?.takeIf { it.isFile }
                val resumer = resumers[record.kind]
                when {
                    file != null -> {
                        val output = CloudOutput.FileResult(file, record.mimeType ?: UNKNOWN_TYPE)
                        state.update { it + record.toJob(CloudJobState.Done(output)) }
                    }
                    record.fileName == null && record.operation != null && resumer != null ->
                        launch(record.toJob(CloudJobState.Running(null))) { resumer.resume(this, record) }
                    else -> records.remove(record.id)
                }
            }
            persist()
        }
    }

    /** Removes results last changed more than [CloudRules.RESULT_DAYS] days ago, and operations as old. */
    suspend fun sweep() {
        mutex.withLock {
            ensureLoaded()
            val cutoff = clock.nowMillis() - CloudRules.RESULT_DAYS * DAY_MILLIS
            val owned = ownedFiles()
            results.dir.listFiles().orEmpty().forEach { file ->
                if (file !in owned && file.lastModified() < cutoff) file.deleteRecursively()
            }
            for (record in records.values.toList()) {
                val gone = record.fileName != null && !File(results.dir, record.fileName).isFile
                val stale = record.fileName == null && record.startedAtMillis < cutoff && !active.containsKey(record.id)
                if (gone || stale) records.remove(record.id)
            }
            state.update { list -> list.filterNot { (it.output() as? CloudOutput.FileResult)?.file?.isFile == false } }
            persist()
        }
    }

    /** Deletes every result no running job owns, and forgets the finished jobs. */
    suspend fun clearResults() {
        mutex.withLock {
            ensureLoaded()
            val owned = ownedFiles()
            results.dir.listFiles().orEmpty().forEach { if (it !in owned) it.deleteRecursively() }
            state.update { list -> list.filter { it.state is CloudJobState.Running } }
            records.keys.retainAll(active.keys)
            persist()
        }
    }

    fun resultsBytes(): Long = results.sizeBytes()

    private fun isRunning(key: String): Boolean = state.value.any { it.key == key && it.state is CloudJobState.Running }

    private fun ownedFiles(): Set<File> = active.values.flatMap { it.files() }.toSet()

    /** Must hold [mutex]. */
    private fun launch(job: CloudJob, work: suspend CloudWork.() -> CloudOutcome<CloudOutput>) {
        val running = Active()
        state.update { it + job }
        running.job = scope.launch(start = CoroutineStart.LAZY) { run(job.id, running, work) }
        active[job.id] = running
        running.job.start()
    }

    private suspend fun run(id: String, running: Active, work: suspend CloudWork.() -> CloudOutcome<CloudOutput>) {
        val outcome = try {
            Work(id, running).work()
        } catch (e: CancellationException) {
            withContext(NonCancellable) { end(id, running, null) }
            throw e
        } catch (e: Exception) {
            CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        }
        withContext(NonCancellable) { end(id, running, outcome) }
    }

    /** Records how job [id] ended; a null [outcome] is a cancel. */
    private suspend fun end(id: String, running: Active, outcome: CloudOutcome<CloudOutput>?) {
        mutex.withLock {
            active.remove(id)
            val ended = outcome.takeUnless { running.cancelled }
            val result = (ended as? CloudOutcome.Ok)?.value
            val kept = (result as? CloudOutput.FileResult)?.takeIf { it.file.isFile }
            running.files().filter { it != kept?.file }.forEach { it.delete() }
            val job = state.value.firstOrNull { it.id == id }
            val endState = when {
                ended == null -> CloudJobState.Cancelled
                ended is CloudOutcome.Failed -> CloudJobState.Failed(ended.error)
                result is CloudOutput.FileResult && kept == null -> CloudJobState.Failed(CloudError.UnexpectedAnswer)
                else -> CloudJobState.Done(result!!)
            }
            if (job != null && kept != null && kept.file.parentFile == results.dir) {
                records[id] = recordOf(job, kept)
            } else {
                records.remove(id)
            }
            persist()
            state.update { list -> list.map { if (it.id == id) it.copy(state = endState) else it } }
        }
    }

    /** Must hold [mutex]: drops [job], deleting its file. */
    private fun forget(job: CloudJob) {
        (job.output() as? CloudOutput.FileResult)?.file?.delete()
        records.remove(job.id)
        state.update { list -> list.filterNot { it.id == job.id } }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        val saved = try {
            store.load()
        } catch (e: IOException) {
            emptyList()
        }
        saved.forEach { records.putIfAbsent(it.id, it) }
        loaded = true
    }

    private suspend fun persist() {
        try {
            store.save(records.values.toList())
        } catch (e: IOException) {
            // The jobs still run; only their memory across a restart is lost.
        }
    }

    private fun recordOf(job: CloudJob, file: CloudOutput.FileResult?): CloudJobRecord = CloudJobRecord(
        id = job.id,
        key = job.key,
        kind = job.kind,
        provider = job.provider,
        projectId = job.projectId,
        baseAssetId = job.baseAssetId,
        title = job.title,
        note = job.note,
        startedAtMillis = job.startedAtMillis,
        fileName = file?.file?.name,
        mimeType = file?.mimeType,
        operation = records[job.id]?.operation,
        model = records[job.id]?.model,
    )

    private fun CloudJobRecord.toJob(jobState: CloudJobState) =
        CloudJob(id, key, kind, provider, projectId, baseAssetId, title, note, startedAtMillis, jobState)

    private fun CloudJob.output(): CloudOutput? = (state as? CloudJobState.Done)?.output

    private inner class Work(override val jobId: String, private val running: Active) : CloudWork {
        override fun progress(fraction: Float?) {
            val value = fraction?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            state.update { list ->
                list.map { if (it.id == jobId && it.state is CloudJobState.Running) it.copy(state = CloudJobState.Running(value)) else it }
            }
        }

        override fun newFile(extension: String): File = results.newFile(jobId, extension).also(running::add)

        override suspend fun remember(operation: String, model: String) {
            mutex.withLock {
                val job = state.value.firstOrNull { it.id == jobId } ?: return
                if (job.state !is CloudJobState.Running || running.cancelled) return
                records[jobId] = recordOf(job, null).copy(operation = operation, model = model)
                persist()
            }
        }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        const val UNKNOWN_TYPE = "application/octet-stream"

        fun isPlainName(name: String): Boolean = name.isNotEmpty() && '/' !in name && '\\' !in name && name != "." && name != ".."
    }
}
