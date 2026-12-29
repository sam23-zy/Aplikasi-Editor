package com.frameflow.studio.core.media.audio

import androidx.media3.common.MimeTypes
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.music.synth.ScoreRenderer
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The built-in music: twelve original tracks composed and synthesized on the phone, rendered to files when first needed. */
interface MusicLibrary {
    val tracks: List<MusicTrack> get() = MusicTrack.entries

    /** Whether [track]'s file is made, so it plays at once; looked up off the caller's thread. */
    suspend fun isReady(track: MusicTrack): Boolean

    /** [track]'s file, rendered the first time. Throws [IOException] when it cannot be made; cancelling stops a render. */
    suspend fun ensure(track: MusicTrack): File

    /** [track] as audio media [id] of a project, `ff-music:<track id>`, which the media locator finds. */
    fun asset(track: MusicTrack, id: String, nowMillis: Long): MediaAsset = MediaAsset(
        id = id,
        uri = OwnedMedia.musicUri(track.id),
        kind = MediaKind.AUDIO,
        displayName = track.title,
        mimeType = MimeTypes.AUDIO_MP4,
        durationUs = track.durationUs,
        hasAudio = true,
        importedAtMillis = nowMillis,
    )

    /** The bytes the rendered music takes. */
    fun sizeBytes(): Long
}

/**
 * Renders each track's score block by block, 48 kHz stereo, into AAC at 192 kbit/s with the
 * phone's encoder. One render per track at a time; different tracks may render side by side.
 */
@Singleton
class SynthMusicLibrary @Inject constructor(
    private val dirs: MediaDirectories,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MusicLibrary {
    private val locks = ConcurrentHashMap<MusicTrack, Mutex>()

    override suspend fun isReady(track: MusicTrack): Boolean = withContext(io) { MusicFiles.file(dirs.music, track).let { it.isFile && it.length() > 0 } }

    override suspend fun ensure(track: MusicTrack): File = withContext(io) {
        val file = MusicFiles.file(dirs.music, track)
        if (isReady(track)) return@withContext file
        locks.getOrPut(track) { Mutex() }.withLock {
            if (isReady(track)) file else MusicFiles.write(dirs.music, track) { part -> render(track, part) }
        }
    }

    override fun sizeBytes(): Long = dirs.music.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0

    private fun CoroutineScope.render(track: MusicTrack, part: File) {
        val writer = AacFileWriter(part, SAMPLE_RATE, CHANNELS, BITRATE)
        try {
            ScoreRenderer(track.score(), SAMPLE_RATE).render { pcm, frames ->
                ensureActive()
                writer.write(pcm, frames * CHANNELS)
            }
            writer.finish()
        } catch (e: CancellationException) {
            writer.abort()
            throw e
        } catch (e: IOException) {
            writer.abort()
            throw e
        } catch (e: RuntimeException) {
            // The encoder reports its failures with runtime exceptions.
            writer.abort()
            throw IOException("Cannot render ${track.id}", e)
        }
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val CHANNELS = 2
        const val BITRATE = 192_000
    }
}
