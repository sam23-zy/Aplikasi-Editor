package com.frameflow.studio.core.ai.engine

import com.frameflow.studio.core.model.MediaAsset

/** Finds a picture's subject, on the phone. */
interface SubjectCutter {
    /** Writes a grey mask of [picture]'s subject among [projectId]'s files: [CutoutResult.Mask]. */
    suspend fun findSubject(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult

    /** Writes [picture] with its background cut away among [projectId]'s files: [CutoutResult.Picture]. */
    suspend fun cutOut(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult
}

sealed interface CutoutResult {
    /** The subject's mask, a project file URI. */
    data class Mask(val maskUri: String) : CutoutResult

    /** The picture with its background cut away, as a new project image. */
    data class Picture(val asset: MediaAsset) : CutoutResult

    data object NoSubject : CutoutResult

    data class Failed(val failure: AiFailure) : CutoutResult
}
