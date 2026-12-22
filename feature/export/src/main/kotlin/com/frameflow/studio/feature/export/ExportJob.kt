package com.frameflow.studio.feature.export

import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.PhotoFormat

/** Something to export, with the choices made for it. [title] is what the progress and notifications show. */
sealed interface ExportJob {
    val title: String

    /** A video project, rendered as an MP4 file. */
    data class Video(val projectId: String, override val title: String, val settings: VideoExportSettings) : ExportJob

    /** A photo project, saved as a picture at [size]; [quality] counts for JPEG and WebP. */
    data class Photo(
        val projectId: String,
        override val title: String,
        val size: PixelSize,
        val format: PhotoFormat,
        val quality: Int,
    ) : ExportJob

    /** A smaller copy of the video at [uri], made without a project. */
    data class Compress(val uri: String, override val title: String, val settings: VideoExportSettings) : ExportJob
}

/** Where the one export at a time has got to. */
sealed interface ExportState {
    data object Idle : ExportState

    /** [percent] is 0–100. A photo stays at 0 until it is saved: its render reports no progress. */
    data class Running(val job: ExportJob, val percent: Int) : ExportState

    /** Saved into the gallery as [uri], in [folder] as the gallery names it ("Movies/FRAMEFLOW"). */
    data class Done(val job: ExportJob, val uri: String, val folder: String, val mimeType: String) : ExportState

    data class Failed(val job: ExportJob, val reason: ExportFailure.Reason) : ExportState
}
