package com.frameflow.studio.feature.editor.work

import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.model.ai.AiProviderId

/** What the editor waits for while it makes or reads media; the timeline, tools and transport wait with it. */
sealed interface EditorWork {
    /** A frame is being saved as a picture for Freeze. */
    data object Freezing : EditorWork

    /** The words of a voiceover are being spoken into a file, to go on a sound lane. */
    data object MakingVoiceover : EditorWork

    /** Work that shows how far it has come, [progress] of the way (0..1, in whole percent), and can be cancelled. */
    sealed interface Measured : EditorWork {
        val progress: Float

        /** The same work at [progress]. */
        fun at(progress: Float): Measured
    }

    /** A clip is being rendered backwards. */
    data class Reversing(override val progress: Float) : Measured {
        override fun at(progress: Float) = copy(progress = progress)
    }

    /** A clip's frames are being compared to find where its scenes change. */
    data class FindingScenes(override val progress: Float) : Measured {
        override fun at(progress: Float) = copy(progress = progress)
    }

    /**
     * A photo's subject is being found, or a layer's cut out; while [downloading], [progress] is of
     * the cut-out model being downloaded first.
     */
    data class FindingSubject(override val progress: Float, val downloading: Boolean) : Measured {
        override fun at(progress: Float) = copy(progress = progress)
    }

    /** The faces in a photo are being found; while [downloading], [progress] is of the face model being downloaded first. */
    data class FindingFaces(override val progress: Float, val downloading: Boolean) : Measured {
        override fun at(progress: Float) = copy(progress = progress)
    }

    /**
     * Smart crop is following the faces in clip [part] of [of]; [progress] is of all of them, or,
     * while [downloading], of the face model being downloaded first.
     */
    data class SmartCropping(override val progress: Float, val part: Int, val of: Int, val downloading: Boolean = false) : Measured {
        override fun at(progress: Float) = copy(progress = progress)
    }

    /**
     * Auto captions is listening to item [part] of [of]; [progress] is of all of them, or, while
     * [downloading], of the language's speech model being downloaded first.
     */
    data class Listening(override val progress: Float, val part: Int, val of: Int, val downloading: Boolean) : Measured {
        override fun at(progress: Float) = copy(progress = progress)
    }

    /**
     * App-wide cloud job [jobId], of [kind], with [provider]: [progress] where the provider's work is
     * measured (0..1, in whole percent), else null; [startedAtMillis] for the time waited. Cancel
     * stops waiting; the provider may still count the request.
     */
    data class Cloud(
        val jobId: String,
        val kind: CloudJobKind,
        val provider: AiProviderId,
        val progress: Float?,
        val startedAtMillis: Long,
    ) : EditorWork
}
