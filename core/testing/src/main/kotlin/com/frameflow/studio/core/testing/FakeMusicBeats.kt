package com.frameflow.studio.core.testing

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.media.audio.MusicBeats
import com.frameflow.studio.core.model.MediaAsset
import kotlinx.coroutines.CompletableDeferred

/**
 * Beats by URI: [grids] holds a grid (or null, for music that cannot be decoded) per URI, and any
 * other URI gets [grid]. [requested] lists the URIs asked for; while [gate] is set, it waits.
 */
class FakeMusicBeats : MusicBeats {
    val grids = mutableMapOf<String, BeatGrid?>()
    var grid: BeatGrid? = BeatGrid.exact(bpm = 120.0, beats = 480)
    var gate: CompletableDeferred<Unit>? = null
    val requested = mutableListOf<String>()

    override suspend fun grid(asset: MediaAsset): BeatGrid? {
        requested += asset.uri
        gate?.await()
        return if (asset.uri in grids) grids[asset.uri] else grid
    }
}
