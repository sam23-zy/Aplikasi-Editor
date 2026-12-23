package com.frameflow.studio.core.media.preview

import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ResolutionPreset

/** What a composition is built for. */
sealed interface RenderTarget {
    /** The editor's preview: at most 720p, at the project's frame rate, so it stays light. */
    data object Preview : RenderTarget

    /**
     * An export: every clip is fitted into [width]×[height], photos last at [frameRate], and
     * faster video is thinned to it. Slower video keeps its own frames; none are invented.
     */
    data class Export(val width: Int, val height: Int, val frameRate: Int) : RenderTarget
}

/** The size the preview draws [canvas] at: the project's own, at no more than 720p. */
fun previewFrameSize(canvas: Canvas): PixelSize {
    val preview = canvas.copy(resolution = minOf(canvas.resolution, MAX_PREVIEW))
    return PixelSize(preview.outputWidth, preview.outputHeight)
}

/** The preview is drawn at no more than this, to stay light. */
private val MAX_PREVIEW = ResolutionPreset.P720
