package com.frameflow.studio.core.testing

import com.frameflow.studio.core.media.audio.Waveform
import com.frameflow.studio.core.media.audio.WaveformSource
import com.frameflow.studio.core.model.MediaAsset

/** Gives the waveforms in [waveforms], by asset id, and null for any other; [requested] lists the assets asked for. */
class FakeWaveformSource : WaveformSource {
    val waveforms = mutableMapOf<String, Waveform>()
    val requested = mutableListOf<String>()

    override suspend fun waveform(asset: MediaAsset, projectId: String): Waveform? {
        requested += asset.id
        return waveforms[asset.id]
    }
}
