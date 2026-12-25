package com.frameflow.studio.core.ai.framing

import com.frameflow.studio.core.media.analysis.FrameReader

/** Opens a video's frames; throws an IOException when the file cannot be read. */
internal fun interface FrameSource {
    fun open(uri: String): FrameReader
}
