package com.frameflow.studio.core.media.preview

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
