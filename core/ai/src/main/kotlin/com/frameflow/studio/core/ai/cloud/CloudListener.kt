package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.CloudError

/** Turns speech into words in the cloud, with the person's own key. */
interface CloudListener {
    /**
     * The words spoken in [document]'s clips and recordings, on its timeline. [language] is a
     * BCP-47 tag, or null to let the provider tell.
     */
    suspend fun captions(projectId: String, document: ProjectDocument, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult>

    /** The words spoken in the sound or video at [uri]. */
    suspend fun transcribe(uri: String, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult>
}

/** A cloud request refused partway through a run; it stops the run with [error]. */
internal class CloudRefusedException(val error: CloudError) : Exception()
