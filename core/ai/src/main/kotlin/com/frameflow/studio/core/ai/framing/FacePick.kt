package com.frameflow.studio.core.ai.framing

import com.frameflow.studio.core.model.FacePoint

/** A face's bounding box, in fractions of the shown picture. */
data class FaceBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val area: Float get() = (right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)
    val center: FacePoint get() = FacePoint((left + right) / 2, (top + bottom) / 2)
}

/** Which faces smart crop keeps in the frame. */
object FacePick {
    /** Faces at least this share of the largest one's area are kept in together. */
    const val GROUP_SHARE = 0.6f

    // So a face at exactly the share is not lost to float rounding.
    private const val SHARE_SLACK = 1e-4f

    /**
     * The point to follow: the centre of the largest face, or of the box around every face whose
     * area is at least [GROUP_SHARE] of the largest; null with no faces.
     */
    fun followPoint(faces: List<FaceBox>): FacePoint? {
        val largest = faces.maxOfOrNull { it.area } ?: return null
        val group = faces.filter { it.area >= largest * (GROUP_SHARE - SHARE_SLACK) }
        if (group.size == 1) return group.single().center
        return FaceBox(group.minOf { it.left }, group.minOf { it.top }, group.maxOf { it.right }, group.maxOf { it.bottom }).center
    }
}
