package com.frameflow.studio.core.ai.mlkit

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions

/** Finds how sure a model is that each pixel belongs to the picture's subject. */
internal interface SubjectModel {
    /** For each pixel of [bitmap], row by row, the confidence (0..1) that it is the subject. */
    suspend fun confidences(bitmap: Bitmap): FloatArray
}

/** Only the confidence mask: the cheapest result the segmenter gives. */
internal fun subjectOptions(): SubjectSegmenterOptions = SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()

/** ML Kit's subject segmentation, through Google Play services; one client per call, closed after it. */
internal class MlKitSubjectModel : SubjectModel {
    override suspend fun confidences(bitmap: Bitmap): FloatArray {
        val segmenter = SubjectSegmentation.getClient(subjectOptions())
        try {
            val mask = segmenter.process(InputImage.fromBitmap(bitmap, 0)).awaitResult().foregroundConfidenceMask
                ?: throw IllegalStateException("No confidence mask")
            mask.rewind()
            return FloatArray(mask.remaining()).also { mask.get(it) }
        } finally {
            segmenter.close()
        }
    }
}
