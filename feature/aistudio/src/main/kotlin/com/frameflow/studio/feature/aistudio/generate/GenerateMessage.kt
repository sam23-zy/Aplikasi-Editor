package com.frameflow.studio.feature.aistudio.generate

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError

/** What a generation screen says once something is over, or where it goes next. */
sealed interface GenerateMessage {
    /** The result was copied into the gallery. */
    data object Saved : GenerateMessage

    /** The result could not be copied into the gallery; it is still there to try again. */
    data object SaveFailed : GenerateMessage

    /** The screen stopped waiting for [provider], which may still count the request. */
    data class Stopped(val provider: AiProviderId) : GenerateMessage

    /** [provider] refused the request, or it was not sent, for [error]'s reason. */
    data class Failed(val error: CloudError, val provider: AiProviderId) : GenerateMessage

    /** The saved result became project [projectId], to open in the editor. */
    data class OpenProject(val projectId: String) : GenerateMessage

    /** The key can reach no model that makes video. */
    data object NoModel : GenerateMessage
}
