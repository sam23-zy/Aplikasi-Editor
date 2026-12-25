package com.frameflow.studio.core.ai.framing

import android.graphics.PointF
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.google.mlkit.vision.face.FaceContour

/** Turns ML Kit's contours of a face found in a crop into a [FaceShape] of the whole photo. */
object FaceShapes {
    /** Each face is searched again for contours in its box grown by this share of its size on every side. */
    const val MARGIN = 0.4f

    /** Faces narrower than this share of the photo are left out. */
    const val MIN_WIDTH_SHARE = 0.05f

    /** A face is enlarged to at least this many pixels wide before its contours are searched (ML Kit asks for 200). */
    const val MIN_CONTOUR_FACE_PX = 240f

    /**
     * The shape of the face whose [contours] were found in a crop at [cropLeft], [cropTop] of a
     * [photoWidth] × [photoHeight] photo, enlarged [cropScale] times before the search: points as
     * fractions of the photo. Brows and lips are closed polygons, along one edge and back along the
     * other. Null when a contour it needs is missing.
     */
    internal fun toPhoto(
        contours: FaceContours,
        cropLeft: Int,
        cropTop: Int,
        photoWidth: Int,
        photoHeight: Int,
        cropScale: Float = 1f,
    ): FaceShape? {
        fun points(type: Int): List<FacePoint>? = contours.points[type]?.takeIf { it.isNotEmpty() }?.map { point: PointF ->
            FacePoint((point.x / cropScale + cropLeft) / photoWidth, (point.y / cropScale + cropTop) / photoHeight)
        }
        fun ring(along: Int, back: Int): List<FacePoint>? {
            val first = points(along) ?: return null
            val second = points(back) ?: return null
            return first + second.reversed()
        }
        return FaceShape(
            oval = points(FaceContour.FACE) ?: return null,
            leftEye = points(FaceContour.LEFT_EYE) ?: return null,
            rightEye = points(FaceContour.RIGHT_EYE) ?: return null,
            leftBrow = ring(FaceContour.LEFT_EYEBROW_TOP, FaceContour.LEFT_EYEBROW_BOTTOM) ?: return null,
            rightBrow = ring(FaceContour.RIGHT_EYEBROW_TOP, FaceContour.RIGHT_EYEBROW_BOTTOM) ?: return null,
            outerLips = ring(FaceContour.UPPER_LIP_TOP, FaceContour.LOWER_LIP_BOTTOM) ?: return null,
            innerMouth = ring(FaceContour.UPPER_LIP_BOTTOM, FaceContour.LOWER_LIP_TOP) ?: return null,
        )
    }
}
