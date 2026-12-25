package com.frameflow.studio.core.ai.cloud.photo

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.model.MediaAsset

/**
 * Photo work a provider does with the person's own key. Each result is a PNG of [CloudWork]'s, in
 * the AI results folder; the photo's own file is never changed. [projectId] says where a photo the
 * project owns (`ff-project:`) is kept.
 */
interface PhotoCloud {
    /** [photo] with what [strokes] brushed on its upright picture removed; every pixel outside the brush is kept exactly. */
    suspend fun erase(projectId: String, photo: MediaAsset, strokes: List<BrushStroke>, work: CloudWork): CloudOutcome<CloudOutput>

    /** [photo] at [factor] (2 or 4) times its size. */
    suspend fun upscale(projectId: String, photo: MediaAsset, factor: Int, work: CloudWork): CloudOutcome<CloudOutput>

    /** [photo] with its detail restored, as [description] (or a neutral one) describes it. */
    suspend fun enhance(projectId: String, photo: MediaAsset, description: String?, work: CloudWork): CloudOutcome<CloudOutput>
}
