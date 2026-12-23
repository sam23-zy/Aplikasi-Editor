package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.model.MediaAsset

/** Where the timeline gets the waveforms of its sound: [WaveformCache] in the app. */
fun interface WaveformSource {
    /** The waveform of [asset], of project [projectId]; null when it cannot be read. */
    suspend fun waveform(asset: MediaAsset, projectId: String): Waveform?
}
