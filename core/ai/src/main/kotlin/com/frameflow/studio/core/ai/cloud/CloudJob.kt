package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import java.io.File
import kotlinx.serialization.Serializable

/** What a cloud job makes. */
enum class CloudJobKind { CAPTIONS, TRANSCRIPT, ERASE, UPSCALE, ENHANCE, IMAGE, MUSIC, VIDEO }

/** A finished job's result. */
sealed interface CloudOutput {
    /** A file in the AI results folder, until it is saved or used. */
    data class FileResult(val file: File, val mimeType: String) : CloudOutput

    /** Words heard: kept in memory only, never written outside a project. */
    data class Heard(val result: HeardResult) : CloudOutput
}

sealed interface CloudJobState {
    /** [progress] is 0–1, or null when the provider does not say. */
    data class Running(val progress: Float?) : CloudJobState

    data class Done(val output: CloudOutput) : CloudJobState

    data class Failed(val error: CloudError) : CloudJobState

    /** The person stopped waiting; the provider may still count the request. */
    data object Cancelled : CloudJobState
}

/**
 * One cloud request and its result. [key] says what it is for (one running job per key);
 * [note] is what the screen that started it needs to use the result later; [baseAssetId] is the
 * photo a photo job was made from.
 */
data class CloudJob(
    val id: String,
    val key: String,
    val kind: CloudJobKind,
    val provider: AiProviderId,
    val projectId: String?,
    val baseAssetId: String?,
    val title: String,
    val note: String?,
    val startedAtMillis: Long,
    val state: CloudJobState,
)

sealed interface CloudStart {
    data class Started(val id: String) : CloudStart

    /** The key, consent or a limit refused it before anything was sent. */
    data class Blocked(val error: CloudError) : CloudStart

    /** A job with this key is already running. */
    data object Busy : CloudStart
}

/** What a job's work can do while it runs. */
interface CloudWork {
    val jobId: String

    /** Reports 0–1, or null when the provider does not say. */
    fun progress(fraction: Float?)

    /** A new file of this job in the AI results folder; deleted with the job unless it is the result. */
    fun newFile(extension: String): File

    /** Saves the provider's [operation] (made with [model]), so the job is checked again after a restart. */
    suspend fun remember(operation: String, model: String)
}

/** A job as it is kept between starts of the app: a finished file, or an operation still running. */
@Serializable
data class CloudJobRecord(
    val id: String,
    val key: String,
    val kind: CloudJobKind,
    val provider: AiProviderId,
    val projectId: String? = null,
    val baseAssetId: String? = null,
    val title: String = "",
    val note: String? = null,
    val startedAtMillis: Long,
    val fileName: String? = null,
    val mimeType: String? = null,
    val operation: String? = null,
    val model: String? = null,
)

interface CloudJobStore {
    suspend fun load(): List<CloudJobRecord>

    suspend fun save(records: List<CloudJobRecord>)
}

/** Picks up a saved operation after a restart. */
fun interface CloudResumer {
    suspend fun resume(work: CloudWork, record: CloudJobRecord): CloudOutcome<CloudOutput>
}
