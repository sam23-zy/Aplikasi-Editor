package com.frameflow.studio.core.testing

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.audio.MusicLibrary
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred

/**
 * A music library that renders nothing: [ensure] records the track in [ensured], waits for [gate]
 * while it is set, throws [failure] when set, and else makes the track [ready]. Its files are names
 * under [dir] that need not exist.
 */
class FakeMusicLibrary(private val dir: File = File("music")) : MusicLibrary {
    val ready = mutableSetOf<MusicTrack>()
    val ensured = mutableListOf<MusicTrack>()
    var failure: IOException? = null
    var gate: CompletableDeferred<Unit>? = null
    var bytes = 0L

    override suspend fun isReady(track: MusicTrack): Boolean = track in ready

    override suspend fun ensure(track: MusicTrack): File {
        ensured += track
        gate?.await()
        failure?.let { throw it }
        ready += track
        return File(dir, "${track.id}-v${track.version}.m4a")
    }

    override fun sizeBytes(): Long = bytes
}
