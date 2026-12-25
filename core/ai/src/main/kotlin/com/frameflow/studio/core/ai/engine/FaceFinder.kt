package com.frameflow.studio.core.ai.engine

import com.frameflow.studio.core.model.ClipFraming
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument

/** Finds faces, on the phone. */
interface FaceFinder {
    /** The outlines of the faces in [picture], largest first. */
    suspend fun findFaces(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): FacesResult

    /**
     * A framing for each main clip of [document] that follows the faces in it, for smart crop: each
     * video or photo of at least [MIN_FOLLOWED_CLIP_US] whose media can be read.
     */
    suspend fun followFaces(projectId: String, document: ProjectDocument, onProgress: (AiProgress) -> Unit): FramingResult

    companion object {
        /** Clips shorter than this on the timeline are left alone by [followFaces]. */
        const val MIN_FOLLOWED_CLIP_US = 500_000L
    }
}

sealed interface FacesResult {
    data class Found(val faces: List<FaceShape>) : FacesResult

    data object NoFace : FacesResult

    data class Failed(val failure: AiFailure) : FacesResult
}

sealed interface FramingResult {
    data class Framed(val framings: List<ClipFraming>) : FramingResult

    data class Failed(val failure: AiFailure) : FramingResult
}
