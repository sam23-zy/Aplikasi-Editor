package com.frameflow.studio.feature.export

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.forHardware
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExportException
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.media.probe.offlineAssetIds
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CanvasRules
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.appendAssets
import java.io.File
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs one export at a time and says how it is going. */
interface ExportController {
    val state: StateFlow<ExportState>

    /** Starts [job]. While another export is running nothing changes, and it returns false. */
    fun start(job: ExportJob): Boolean

    /** Stops the running export; what it wrote is deleted. */
    fun cancel()

    /** Puts a finished or failed export away. */
    fun dismiss()
}

/**
 * The app's exports. A job checks the free space, starts [ExportService] so it carries on when the
 * person leaves the app, renders into app storage, copies the file into the gallery and deletes the
 * render. A failure or a cancel deletes whatever was written; a cancel once the copy into the
 * gallery has begun lets the copy finish.
 */
@Singleton
class ExportManager @Inject constructor(
    private val projects: ProjectRepository,
    private val access: MediaAccess,
    private val locator: MediaLocator,
    private val probe: MediaProbe,
    private val catalog: EncoderCatalog,
    private val engine: ExportEngine,
    private val service: ExportServiceStarter,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ExportController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val current = MutableStateFlow<ExportState>(ExportState.Idle)
    private var running: Job? = null

    /** Set while the render is copied into the gallery: that copy is never stopped half-way. */
    private var saving = false

    override val state: StateFlow<ExportState> = current.asStateFlow()

    override fun start(job: ExportJob): Boolean {
        if (current.value is ExportState.Running) return false
        current.value = ExportState.Running(job, 0)
        val previous = running
        running = scope.launch {
            // A cancelled export may still be deleting its file.
            previous?.join()
            run(job)
        }
        return true
    }

    override fun cancel() {
        // Cancel once the copy has begun would leave half a file in the gallery: it finishes, and
        // the export ends as saved.
        if (current.value !is ExportState.Running || saving) return
        running?.cancel()
        current.value = ExportState.Idle
    }

    override fun dismiss() {
        val state = current.value
        if (state is ExportState.Done || state is ExportState.Failed) current.value = ExportState.Idle
    }

    private suspend fun run(job: ExportJob) {
        var output: File? = null
        try {
            val work = prepare(job)
            val dir = withContext(io) { engine.workDir() }
            if (!withContext(io) { engine.hasRoomFor(dir, work.bytes) }) {
                current.value = ExportState.Failed(job, ExportFailure.Reason.NO_SPACE)
                return
            }
            service.start()
            val file = File(dir, "${UUID.randomUUID()}.${work.extension}").also { output = it }
            work.render(file) { percent -> current.value = ExportState.Running(job, percent) }
            saving = true
            withContext(NonCancellable) {
                val uri = engine.save(file, work.displayName, work.mimeType, work.kind)
                current.value = ExportState.Done(job, uri, engine.folderName(work.kind), work.mimeType)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            current.value = ExportState.Failed(job, reasonFor(e))
        } finally {
            saving = false
            output?.let { file -> withContext(NonCancellable + io) { file.delete() } }
        }
    }

    private suspend fun prepare(job: ExportJob): Work = when (job) {
        is ExportJob.Video -> {
            val document = projects.document(job.projectId)
            val offline = access.offlineAssetIds(document, locator)
            videoWork(document, offline, job.settings, ExportRules.fileName(document.name, clock.nowMillis(), ZoneId.systemDefault(), VIDEO_EXTENSION))
        }
        is ExportJob.Compress -> {
            val asset = probe.probe(job.uri, null).getOrElse { throw ExportFailure(ExportFailure.Reason.MEDIA_MISSING, it) }
            if (asset.kind != MediaKind.VIDEO) throw ExportFailure(ExportFailure.Reason.MEDIA_MISSING)
            videoWork(compressDocument(asset, job, clock.nowMillis()), emptySet(), job.settings, ExportRules.compressedName(job.title))
        }
        is ExportJob.Photo -> {
            val document = projects.document(job.projectId)
            val spec = PhotoSpec.of(document) { locator.uriOf(it, job.projectId) } ?: throw ExportFailure(ExportFailure.Reason.MEDIA_MISSING)
            Work(
                bytes = photoBytes(job.size, job.format),
                displayName = ExportRules.fileName(document.name, clock.nowMillis(), ZoneId.systemDefault(), job.format.extension),
                mimeType = job.format.mimeType,
                kind = SavedKind.PHOTO,
                extension = job.format.extension,
                render = { output, _ -> engine.renderPhoto(spec, job.size, job.format, job.quality, output) },
            )
        }
    }

    private fun videoWork(document: ProjectDocument, offline: Set<String>, settings: VideoExportSettings, displayName: String): Work =
        Work(
            // Offline media stays in the file as black and silence, so the whole length counts; the
            // bitrate is the one the encoders this export may use take.
            bytes = VideoChoices.estimateBytes(
                RenderPlanner.plan(document, offline),
                settings,
                catalog.forHardware(!settings.softwareEncoders),
            ),
            displayName = displayName,
            mimeType = VIDEO_MIME_TYPE,
            kind = SavedKind.VIDEO,
            extension = VIDEO_EXTENSION,
            render = { output, progress -> engine.renderVideo(document, offline, settings, output).collect { progress(it) } },
        )

    /** An export ready to render: about how big it is, what it is saved as, and how it is made. */
    private class Work(
        val bytes: Long,
        val displayName: String,
        val mimeType: String,
        val kind: SavedKind,
        val extension: String,
        val render: suspend (output: File, progress: (Int) -> Unit) -> Unit,
    )

    private companion object {
        const val VIDEO_EXTENSION = "mp4"
        const val VIDEO_MIME_TYPE = "video/mp4"
    }
}

/**
 * What Compress renders: the whole of [asset] as one clip, on a canvas of the video's own shape so
 * nothing is cropped or bordered. It is never stored, so no project is made.
 */
internal fun compressDocument(asset: MediaAsset, job: ExportJob.Compress, nowMillis: Long): ProjectDocument {
    val empty = ProjectDocument(
        id = COMPRESS_ID,
        name = job.title,
        type = ProjectType.VIDEO,
        canvas = Canvas(CanvasRules.photoAspect(asset), job.settings.resolution, job.settings.frameRate),
        createdAtMillis = nowMillis,
        updatedAtMillis = nowMillis,
    )
    // A video's clip runs for the video's length; the photo duration is never used.
    return empty.appendAssets(listOf(asset), photoDurationUs = 1, newId = { COMPRESS_ID }, nowMillis = nowMillis)
}

private const val COMPRESS_ID = "compress"

/** A generous size for a picture before it is written: four bytes a pixel for PNG, two for JPEG and WebP. */
private fun photoBytes(size: PixelSize, format: PhotoFormat): Long =
    size.width.toLong() * size.height * (if (format == PhotoFormat.PNG) 4 else 2)

private fun reasonFor(error: Exception): ExportFailure.Reason = when (error) {
    is PhotoExportException -> when (error.reason) {
        PhotoExportException.Reason.MEDIA_MISSING -> ExportFailure.Reason.MEDIA_MISSING
        PhotoExportException.Reason.TOO_LARGE -> ExportFailure.Reason.UNKNOWN
        PhotoExportException.Reason.ENCODE -> ExportFailure.Reason.ENCODER
    }
    // The project's own file is gone or damaged.
    is ProjectUnavailableException -> ExportFailure.Reason.MEDIA_MISSING
    else -> ExportFailure.from(error).reason
}
