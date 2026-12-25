package com.frameflow.studio.core.ai.cutout

import android.graphics.Bitmap
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.SubjectCutter
import com.frameflow.studio.core.ai.mlkit.MlKitSubjectModel
import com.frameflow.studio.core.ai.mlkit.SubjectModel
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Finds a picture's subject with ML Kit's subject segmentation, downloading the model first when
 * it is missing. The model sees the picture upright with its long side at most [MAX_SIDE]; masks
 * and cut-outs are new project files (`cutout-<id>.png`), never written over an old one, and a file
 * a cancelled job began is deleted.
 */
class MlKitSubjectCutter internal constructor(
    private val pictures: UprightPictures,
    private val locator: MediaLocator,
    private val installer: EngineInstaller,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val model: SubjectModel,
) : SubjectCutter {

    @Inject
    constructor(
        pictures: UprightPictures,
        locator: MediaLocator,
        installer: EngineInstaller,
        ids: IdGenerator,
        clock: Clock,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(pictures, locator, installer, ids, clock, io, MlKitSubjectModel())

    override suspend fun findSubject(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult =
        withSubject(projectId, picture, onProgress) { bitmap, confidence ->
            val grey = ByteArray(confidence.size) { (confidence[it].coerceIn(0f, 1f) * 255).roundToInt().toByte() }
            val png = GreyPng.encode(bitmap.width, bitmap.height, grey)
            val file = write(projectId) { it.write(png) }
            CutoutResult.Mask(OwnedMedia.projectUri(file.name))
        }

    override suspend fun cutOut(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult =
        withSubject(projectId, picture, onProgress) { bitmap, confidence ->
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                val alpha = (Coverage.alpha(confidence[i], Coverage.DEFAULT_FEATHER, Coverage.DEFAULT_EDGE) * 255).roundToInt()
                pixels[i] = (alpha shl 24) or (pixels[i] and 0x00FFFFFF)
            }
            val cut = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            val file = try {
                write(projectId) { stream ->
                    if (!cut.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, stream)) throw IOException("The picture was not encoded")
                }
            } finally {
                cut.recycle()
            }
            CutoutResult.Picture(
                MediaAsset(
                    id = file.nameWithoutExtension.removePrefix("${OwnedMedia.CUTOUT_PREFIX}-"),
                    uri = OwnedMedia.projectUri(file.name),
                    kind = MediaKind.IMAGE,
                    displayName = picture.displayName,
                    mimeType = MIME_TYPE,
                    width = width,
                    height = height,
                    rotationDegrees = 0,
                    sizeBytes = file.length(),
                    importedAtMillis = clock.nowMillis(),
                ),
            )
        }

    /**
     * Makes sure the model is there, reads [picture] upright and asks the model; [save] gets the
     * picture and the confidence of each pixel when there is a subject, and writes the result.
     */
    private suspend fun withSubject(
        projectId: String,
        picture: MediaAsset,
        onProgress: (AiProgress) -> Unit,
        save: suspend (Bitmap, FloatArray) -> CutoutResult,
    ): CutoutResult {
        engineFailure(onProgress)?.let { return CutoutResult.Failed(it) }
        if (picture.kind != MediaKind.IMAGE) return CutoutResult.Failed(AiFailure.UNREADABLE)
        val bitmap = withContext(io) { pictures.decode(locator.uriOf(picture, projectId), picture.rotationDegrees, MAX_SIDE) }
            ?: return CutoutResult.Failed(AiFailure.UNREADABLE)
        try {
            onProgress(AiProgress.Working(0f))
            val confidence = try {
                model.confidences(bitmap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return CutoutResult.Failed(AiFailure.ENGINE_FAILED)
            }
            if (confidence.size != bitmap.width * bitmap.height) return CutoutResult.Failed(AiFailure.ENGINE_FAILED)
            if (!MaskStats.subjectFound(confidence)) return CutoutResult.NoSubject
            onProgress(AiProgress.Working(WRITING))
            val result = try {
                withContext(io) { save(bitmap, confidence) }
            } catch (e: IOException) {
                return CutoutResult.Failed(AiFailure.NO_SPACE)
            }
            onProgress(AiProgress.Working(1f))
            return result
        } finally {
            bitmap.recycle()
        }
    }

    /** Why the model cannot run, after downloading it when it is missing; null when it is ready. */
    private suspend fun engineFailure(onProgress: (AiProgress) -> Unit): AiFailure? {
        var status = installer.status(AiEngine.SUBJECTS)
        if (status.state == EngineState.DOWNLOADABLE || status.state == EngineState.DOWNLOADING) {
            onProgress(AiProgress.Downloading(0f))
            status = installer.install(AiEngine.SUBJECTS) { onProgress(AiProgress.Downloading(it.coerceIn(0f, 1f))) }
        }
        return when (status.state) {
            EngineState.READY -> null
            EngineState.UNAVAILABLE -> AiFailure.ENGINE_UNAVAILABLE
            EngineState.DOWNLOADABLE, EngineState.DOWNLOADING -> AiFailure.DOWNLOAD_FAILED
        }
    }

    /**
     * Writes a new `cutout-<id>.png` of project [projectId] with [content]: first to a `.part` file,
     * renamed when complete. A file already there is never written over.
     */
    private suspend fun write(projectId: String, content: (FileOutputStream) -> Unit): File {
        val file = generateSequence { locator.newProjectFile(projectId, OwnedMedia.CUTOUT_PREFIX, EXTENSION, ids.newId()) }
            .take(MAX_NAME_TRIES)
            .firstOrNull { !it.exists() }
            ?: throw IOException("No free name for a cut-out")
        val part = File(file.parentFile, file.name + PART)
        try {
            FileOutputStream(part).use(content)
            if (!part.renameTo(file)) throw IOException("The cut-out could not take its name")
            currentCoroutineContext().ensureActive()
            return file
        } catch (e: Throwable) {
            // Nobody will use a half-written or abandoned file.
            part.delete()
            file.delete()
            throw e
        }
    }

    companion object {
        /** The longest side the model sees. */
        const val MAX_SIDE = 2048

        private const val EXTENSION = "png"
        private const val PART = ".part"
        private const val MIME_TYPE = "image/png"
        private const val MAX_NAME_TRIES = 5
        private const val WRITING = 0.8f

        /** PNG ignores it; lossless at any value. */
        private const val PNG_QUALITY = 100
    }
}
