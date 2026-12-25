package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.FaceFinder
import com.frameflow.studio.core.ai.engine.FacesResult
import com.frameflow.studio.core.ai.engine.FramingResult
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import kotlinx.coroutines.CompletableDeferred

/**
 * Gives [facesResult] for a picture and [framingResult] for a project; [requests] lists
 * "faces:<asset id>" and "follow:<project id>", and [followed] the documents whose faces were
 * followed. While [gate] is set, it reports [gateProgress] and waits.
 */
class FakeFaceFinder : FaceFinder {
    var facesResult: FacesResult = FacesResult.Found(listOf(testFace()))
    var framingResult: FramingResult = FramingResult.Framed(emptyList())
    var gate: CompletableDeferred<Unit>? = null
    var gateProgress: AiProgress = AiProgress.Working(0.5f)
    val requests = mutableListOf<String>()
    val followed = mutableListOf<ProjectDocument>()

    override suspend fun findFaces(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): FacesResult {
        requests += "faces:${picture.id}"
        pause(onProgress)
        return facesResult
    }

    override suspend fun followFaces(projectId: String, document: ProjectDocument, onProgress: (AiProgress) -> Unit): FramingResult {
        requests += "follow:$projectId"
        followed += document
        pause(onProgress)
        return framingResult
    }

    private suspend fun pause(onProgress: (AiProgress) -> Unit) {
        onProgress(AiProgress.Working(0f))
        gate?.let {
            onProgress(gateProgress)
            it.await()
        }
        onProgress(AiProgress.Working(1f))
    }
}

/** A valid face centred at [centerX], [centerY] (fractions of the photo), [size] of it wide. */
fun testFace(centerX: Float = 0.5f, centerY: Float = 0.45f, size: Float = 0.4f): FaceShape {
    fun ring(points: Int, x: Float, y: Float, radiusX: Float, radiusY: Float) = List(points) { i ->
        val angle = 2 * Math.PI * i / points
        FacePoint((x + radiusX * Math.cos(angle)).toFloat(), (y + radiusY * Math.sin(angle)).toFloat())
    }
    val half = size / 2
    return FaceShape(
        oval = ring(36, centerX, centerY, half, half * 1.25f),
        leftEye = ring(16, centerX - half * 0.4f, centerY - half * 0.25f, half * 0.15f, half * 0.07f),
        rightEye = ring(16, centerX + half * 0.4f, centerY - half * 0.25f, half * 0.15f, half * 0.07f),
        leftBrow = ring(10, centerX - half * 0.4f, centerY - half * 0.45f, half * 0.2f, half * 0.04f),
        rightBrow = ring(10, centerX + half * 0.4f, centerY - half * 0.45f, half * 0.2f, half * 0.04f),
        outerLips = ring(20, centerX, centerY + half * 0.5f, half * 0.3f, half * 0.1f),
        innerMouth = ring(18, centerX, centerY + half * 0.5f, half * 0.2f, half * 0.04f),
    )
}
