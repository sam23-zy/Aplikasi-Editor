package com.frameflow.studio.core.ai.framing

import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.FaceFinder
import com.frameflow.studio.core.ai.engine.FacesResult
import com.frameflow.studio.core.ai.engine.FramingResult
import com.frameflow.studio.core.ai.engine.failureBeforeRun
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.analysis.FrameReader
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.shownAspect
import com.frameflow.studio.core.model.shownPoint
import java.io.IOException
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Finds faces with ML Kit face detection, downloading the model first when it is missing.
 *
 * A photo's faces are found in two passes, because ML Kit gives contours for only the most
 * prominent face: every face's box first, then each face again, alone in a crop around it, with
 * all contours. For smart crop, a clip's frames are read twice a second (at most [MAX_SAMPLES]),
 * fitted into [FRAME_SIDE] px, and the faces in each give the point the framing follows.
 */
class MlKitFaceFinder internal constructor(
    private val pictures: UprightPictures,
    private val locator: MediaLocator,
    private val installer: EngineInstaller,
    private val frames: FrameSource,
    private val io: CoroutineDispatcher,
    private val models: () -> FaceModel,
) : FaceFinder {

    @Inject
    constructor(
        pictures: UprightPictures,
        locator: MediaLocator,
        installer: EngineInstaller,
        sampler: FrameSampler,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(pictures, locator, installer, FrameSource(sampler::open), io, { MlKitFaceModel() })

    override suspend fun findFaces(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): FacesResult {
        installer.failureBeforeRun(AiEngine.FACES, onProgress)?.let { return FacesResult.Failed(it) }
        if (picture.kind != MediaKind.IMAGE) return FacesResult.Failed(AiFailure.UNREADABLE)
        val photo = withContext(io) { pictures.decode(locator.uriOf(picture, projectId), picture.rotationDegrees, PHOTO_SIDE) }
            ?: return FacesResult.Failed(AiFailure.UNREADABLE)
        val model = models()
        try {
            onProgress(AiProgress.Working(0f))
            val boxes = model.boxes(photo, accurate = true, minFaceSize = FaceShapes.MIN_WIDTH_SHARE)
                .filter { it.height > 0f && it.width >= FaceShapes.MIN_WIDTH_SHARE * photo.width }
                .sortedByDescending { it.area }
                .take(MAX_FACES)
            if (boxes.isEmpty()) return FacesResult.NoFace
            val shapes = boxes.mapIndexedNotNull { i, box ->
                currentCoroutineContext().ensureActive()
                shapeOf(model, photo, box).also { onProgress(AiProgress.Working((i + 1f) / boxes.size)) }
            }
            return if (shapes.isEmpty()) FacesResult.NoFace else FacesResult.Found(shapes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return FacesResult.Failed(AiFailure.ENGINE_FAILED)
        } finally {
            model.close()
            photo.recycle()
        }
    }

    /** The face in [box] of [photo], searched alone in a crop around it; null when its contours are not found. */
    private suspend fun shapeOf(model: FaceModel, photo: Bitmap, box: PixelBox): FaceShape? {
        val left = floor(box.left - box.width * FaceShapes.MARGIN).toInt().coerceIn(0, photo.width - 1)
        val top = floor(box.top - box.height * FaceShapes.MARGIN).toInt().coerceIn(0, photo.height - 1)
        val right = ceil(box.right + box.width * FaceShapes.MARGIN).toInt().coerceIn(left + 1, photo.width)
        val bottom = ceil(box.bottom + box.height * FaceShapes.MARGIN).toInt().coerceIn(top + 1, photo.height)
        val crop = Bitmap.createBitmap(photo, left, top, right - left, bottom - top)
        val scale = max(1f, FaceShapes.MIN_CONTOUR_FACE_PX / box.width)
        val searched = if (scale > 1f) {
            crop.scale((crop.width * scale).roundToInt(), (crop.height * scale).roundToInt())
        } else {
            crop
        }
        try {
            val contours = model.contours(searched) ?: return null
            val shape = FaceShapes.toPhoto(contours, left, top, photo.width, photo.height, cropScale = searched.width.toFloat() / crop.width)
            return shape?.takeIf { it.isValid }
        } finally {
            if (searched !== crop) searched.recycle()
            if (crop !== photo) crop.recycle()
        }
    }

    override suspend fun followFaces(projectId: String, document: ProjectDocument, onProgress: (AiProgress) -> Unit): FramingResult {
        installer.failureBeforeRun(AiEngine.FACES, onProgress)?.let { return FramingResult.Failed(it) }
        val clips = document.timeline.mainTrack?.clips.orEmpty().mapNotNull { clip ->
            val asset = document.asset(clip.assetId)?.takeIf { it.kind == MediaKind.VIDEO || it.kind == MediaKind.IMAGE }
            if (asset != null && clip.durationUs >= MIN_CLIP_US) clip to asset else null
        }
        val frameAspect = document.canvas.outputWidth.toFloat() / document.canvas.outputHeight
        val model = models()
        try {
            val framings = clips.mapIndexedNotNull { i, (clip, asset) ->
                val report = { fraction: Float -> onProgress(AiProgress.Working(fraction, part = i + 1, of = clips.size)) }
                report(0f)
                val input = if (asset.kind == MediaKind.VIDEO) {
                    videoFaces(model, projectId, clip, asset, frameAspect, report)
                } else {
                    photoFaces(model, projectId, clip, asset, frameAspect)
                }
                report(1f)
                input?.let(FramingPath::follow)
            }
            return FramingResult.Framed(framings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return FramingResult.Failed(AiFailure.ENGINE_FAILED)
        } finally {
            model.close()
        }
    }

    /** The faces in [clip]'s frames; null when the video cannot be read at all. */
    private suspend fun videoFaces(
        model: FaceModel,
        projectId: String,
        clip: Clip,
        asset: MediaAsset,
        frameAspect: Float,
        report: (Float) -> Unit,
    ): FollowInput? {
        val reader: FrameReader = try {
            withContext(io) { frames.open(locator.uriOf(asset, projectId)) }
        } catch (e: IOException) {
            return null
        }
        try {
            val times = sampleTimes(clip.sourceStartUs, clip.sourceEndUs)
            val points = ArrayList<FacePoint?>(times.size)
            var frameSize: Pair<Int, Int>? = null
            times.forEachIndexed { k, atUs ->
                currentCoroutineContext().ensureActive()
                val frame = withContext(io) { reader.exactFrame(atUs, FRAME_SIDE) }
                points += frame?.let {
                    if (frameSize == null) frameSize = it.width to it.height
                    val bitmap = Bitmap.createBitmap(it.argb, it.width, it.height, Bitmap.Config.ARGB_8888)
                    try {
                        followPoint(model.boxes(bitmap, accurate = false, minFaceSize = CLIP_MIN_FACE), it.width, it.height, clip.transform)
                    } finally {
                        bitmap.recycle()
                    }
                }
                report((k + 1f) / times.size)
            }
            val (width, height) = frameSize ?: return null
            return FollowInput(clip.id, pictureAspect(clip.transform, asset, width, height), frameAspect, times, points)
        } finally {
            reader.close()
        }
    }

    /** The faces in a photo clip: one accurate search, at its start; null when it cannot be read. */
    private suspend fun photoFaces(model: FaceModel, projectId: String, clip: Clip, asset: MediaAsset, frameAspect: Float): FollowInput? {
        val bitmap = withContext(io) { pictures.decode(locator.uriOf(asset, projectId), asset.rotationDegrees, CLIP_PHOTO_SIDE) } ?: return null
        try {
            val point = followPoint(model.boxes(bitmap, accurate = true, minFaceSize = CLIP_MIN_FACE), bitmap.width, bitmap.height, clip.transform)
            return FollowInput(clip.id, pictureAspect(clip.transform, asset, bitmap.width, bitmap.height), frameAspect, listOf(0L), listOf(point))
        } finally {
            bitmap.recycle()
        }
    }

    /** The shown picture's aspect: from the asset's size, or from an upright [width] × [height] read when it has none. */
    private fun pictureAspect(transform: ClipTransform, asset: MediaAsset, width: Int, height: Int): Float =
        if (asset.width > 0 && asset.height > 0) {
            if (asset.isRotatedSideways) transform.shownAspect(asset.height, asset.width) else transform.shownAspect(asset.width, asset.height)
        } else {
            transform.shownAspect(width, height)
        }

    internal companion object {
        /** Photos are searched for faces at most this big. */
        const val PHOTO_SIDE = 2048

        /** Photos on the timeline are searched for faces to follow at most this big. */
        const val CLIP_PHOTO_SIDE = 1024
        const val MAX_FACES = 10

        /** Video frames are fitted into this square. */
        const val FRAME_SIDE = 480
        const val MAX_SAMPLES = 240
        const val SAMPLES_PER_SECOND = 2

        /** Faces to follow are at least this share of the picture's width. */
        const val CLIP_MIN_FACE = 0.1f

        /** Clips shorter than this are left alone. */
        const val MIN_CLIP_US = FaceFinder.MIN_FOLLOWED_CLIP_US

        /** Twice a second across the source range, at most [MAX_SAMPLES], each at the centre of its share. */
        fun sampleTimes(sourceStartUs: Long, sourceEndUs: Long): List<Long> {
            val lengthUs = sourceEndUs - sourceStartUs
            if (lengthUs <= 0) return emptyList()
            val count = min(MAX_SAMPLES.toLong(), max(2L, ceil(lengthUs * SAMPLES_PER_SECOND / 1_000_000.0).toLong())).toInt()
            return List(count) { k -> sourceStartUs + (2L * k + 1) * lengthUs / (2L * count) }
        }

        /**
         * The point to follow in a [width] × [height] upright picture with faces at [boxes], as a
         * fraction of the picture [transform] shows; faces cropped away are not followed.
         */
        fun followPoint(boxes: List<PixelBox>, width: Int, height: Int, transform: ClipTransform): FacePoint? {
            val shown = boxes.mapNotNull { box ->
                val a = transform.shownPoint(box.left / width, box.top / height)
                val b = transform.shownPoint(box.right / width, box.bottom / height)
                val face = FaceBox(
                    min(a[0], b[0]).coerceIn(0f, 1f),
                    min(a[1], b[1]).coerceIn(0f, 1f),
                    max(a[0], b[0]).coerceIn(0f, 1f),
                    max(a[1], b[1]).coerceIn(0f, 1f),
                )
                face.takeIf { it.area > 0f }
            }
            return FacePick.followPoint(shown)
        }
    }
}
