package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** A point of a face, as fractions of the upright photo with y down. */
@Serializable
data class FacePoint(val x: Float, val y: Float)

/** The outlines of one face found in the photo, each a closed polygon. */
@Serializable
data class FaceShape(
    val oval: List<FacePoint>,
    val leftEye: List<FacePoint>,
    val rightEye: List<FacePoint>,
    val leftBrow: List<FacePoint>,
    val rightBrow: List<FacePoint>,
    val outerLips: List<FacePoint>,
    val innerMouth: List<FacePoint>,
) {
    val polygons: List<List<FacePoint>> get() = listOf(oval, leftEye, rightEye, leftBrow, rightBrow, outerLips, innerMouth)

    /** Each polygon has [MIN_POINTS]..[MAX_POINTS] points, all finite and within −0.5..1.5. */
    val isValid: Boolean
        get() = polygons.all { polygon ->
            polygon.size in MIN_POINTS..MAX_POINTS && polygon.all { it.isInRange() }
        }

    private fun FacePoint.isInRange(): Boolean =
        x.isFinite() && y.isFinite() && x in MIN_COORDINATE..MAX_COORDINATE && y in MIN_COORDINATE..MAX_COORDINATE

    companion object {
        const val MIN_POINTS = 3
        const val MAX_POINTS = 64
        private const val MIN_COORDINATE = -0.5f
        private const val MAX_COORDINATE = 1.5f
    }
}

/**
 * Portrait retouching for the [faces] found in the photo: [smooth] skin, [even] tone, brighter
 * [eyes] and whiter [teeth], each 0..1.
 */
@Serializable
data class PhotoRetouch(
    val faces: List<FaceShape>,
    val smooth: Float = 0.5f,
    val even: Float = 0.3f,
    val eyes: Float = 0.3f,
    val teeth: Float = 0f,
) {
    val isValid: Boolean
        get() = faces.size in 1..MAX_FACES && faces.all { it.isValid } &&
            listOf(smooth, even, eyes, teeth).all { it.isFinite() && it in 0f..1f }

    /** Whether it changes the picture at all: some strength is above 0. At 0 every pixel stays as it was. */
    val isActive: Boolean get() = smooth > 0f || even > 0f || eyes > 0f || teeth > 0f

    companion object {
        const val MAX_FACES = 10
    }
}
