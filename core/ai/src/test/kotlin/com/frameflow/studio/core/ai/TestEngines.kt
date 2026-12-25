package com.frameflow.studio.core.ai

import android.graphics.PointF
import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.framing.FaceContours
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import com.google.mlkit.vision.face.FaceContour
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Answers [status]; an install records the engine, reports half and gives [installResult]. */
internal class TestInstaller : EngineInstaller {
    var status = EngineStatus(EngineState.READY)
    var installResult = EngineStatus(EngineState.READY)
    val installs = mutableListOf<AiEngine>()

    override suspend fun status(engine: AiEngine): EngineStatus = status

    override suspend fun install(engine: AiEngine, onProgress: (Float) -> Unit): EngineStatus {
        installs += engine
        onProgress(0.5f)
        status = installResult
        return installResult
    }
}

/** A media locator over fresh folders in [root]. */
internal fun testLocator(root: File) = MediaLocator(
    MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders")),
)

/**
 * Contours like ML Kit's for a face filling the [size] square at [left], [top]: 36 points round the
 * face, 16 round each eye, 5 along each edge of a brow, 11 and 9 along the upper lip, 9 and 9 along
 * the lower lip.
 */
internal fun faceContours(left: Float, top: Float, size: Float): FaceContours {
    fun ring(cx: Float, cy: Float, r: Float, n: Int) = List(n) { i ->
        val a = 2 * PI * i / n
        PointF(left + size * cx + size * r * cos(a).toFloat(), top + size * cy + size * r * sin(a).toFloat())
    }
    fun line(x0: Float, x1: Float, y: Float, n: Int) = List(n) { i -> PointF(left + size * (x0 + (x1 - x0) * i / (n - 1)), top + size * y) }
    return FaceContours(
        mapOf(
            FaceContour.FACE to ring(0.5f, 0.5f, 0.45f, 36),
            FaceContour.LEFT_EYE to ring(0.35f, 0.4f, 0.05f, 16),
            FaceContour.RIGHT_EYE to ring(0.65f, 0.4f, 0.05f, 16),
            FaceContour.LEFT_EYEBROW_TOP to line(0.25f, 0.45f, 0.3f, 5),
            FaceContour.LEFT_EYEBROW_BOTTOM to line(0.25f, 0.45f, 0.33f, 5),
            FaceContour.RIGHT_EYEBROW_TOP to line(0.55f, 0.75f, 0.3f, 5),
            FaceContour.RIGHT_EYEBROW_BOTTOM to line(0.55f, 0.75f, 0.33f, 5),
            FaceContour.UPPER_LIP_TOP to line(0.38f, 0.62f, 0.7f, 11),
            FaceContour.UPPER_LIP_BOTTOM to line(0.4f, 0.6f, 0.73f, 9),
            FaceContour.LOWER_LIP_TOP to line(0.4f, 0.6f, 0.74f, 9),
            FaceContour.LOWER_LIP_BOTTOM to line(0.38f, 0.62f, 0.78f, 9),
            FaceContour.NOSE_BRIDGE to line(0.5f, 0.5f, 0.5f, 2),
        ),
    )
}
