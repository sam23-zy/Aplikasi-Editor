package com.frameflow.studio.core.ai.framing

import android.graphics.Bitmap
import android.graphics.PointF
import com.frameflow.studio.core.ai.mlkit.awaitResult
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.Closeable

/** A face's box in the pixels of the picture it was found in. */
internal data class PixelBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val area: Float get() = width.coerceAtLeast(0f) * height.coerceAtLeast(0f)
}

/** The contour points of one face, in the pixels of the picture searched, keyed by [FaceContour] type. */
internal data class FaceContours(val points: Map<Int, List<PointF>>)

/** Finds faces in pictures. Close it when the run is over. */
internal interface FaceModel : Closeable {
    /** The boxes of the faces in [bitmap] at least [minFaceSize] of its width; [accurate] is slower and finds more. */
    suspend fun boxes(bitmap: Bitmap, accurate: Boolean, minFaceSize: Float): List<PixelBox>

    /** The contours of the most prominent face in [bitmap]; null when there is none. */
    suspend fun contours(bitmap: Bitmap): FaceContours?

    override fun close()
}

/**
 * ML Kit face detection through Google Play services. Each set of options keeps one detector for
 * the run, closed with the model.
 */
internal class MlKitFaceModel : FaceModel {
    private val detectors = mutableMapOf<String, FaceDetector>()

    private fun detector(key: String, options: () -> FaceDetectorOptions): FaceDetector =
        synchronized(detectors) { detectors.getOrPut(key) { FaceDetection.getClient(options()) } }

    override suspend fun boxes(bitmap: Bitmap, accurate: Boolean, minFaceSize: Float): List<PixelBox> {
        val detector = detector("boxes $accurate $minFaceSize") {
            FaceDetectorOptions.Builder()
                .setPerformanceMode(if (accurate) FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE else FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(minFaceSize)
                .build()
        }
        return detector.process(InputImage.fromBitmap(bitmap, 0)).awaitResult().map { face ->
            val box = face.boundingBox
            PixelBox(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat())
        }
    }

    override suspend fun contours(bitmap: Bitmap): FaceContours? {
        val detector = detector("contours") {
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .build()
        }
        // Only the most prominent face has contours.
        val face = detector.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
            .firstOrNull { it.getContour(FaceContour.FACE) != null } ?: return null
        return FaceContours(face.allContours.associate { it.faceContourType to it.points.map { point -> PointF(point.x, point.y) } })
    }

    override fun close() {
        synchronized(detectors) {
            detectors.values.forEach { it.close() }
            detectors.clear()
        }
    }
}
