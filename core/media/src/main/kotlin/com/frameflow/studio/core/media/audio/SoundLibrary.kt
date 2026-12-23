package com.frameflow.studio.core.media.audio

import androidx.media3.common.MimeTypes
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.SoundFiles
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The built-in sounds as files, made the first time each is needed, and as media for a project. */
@Singleton
class SoundLibrary @Inject constructor(
    private val dirs: MediaDirectories,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private val writing = Mutex()

    /** The file of [sound], written in full (never half) the first time it is asked for. */
    suspend fun ensure(sound: Sound): File = withContext(io) {
        val file = SoundFiles.file(dirs.sounds, sound.id)
        if (file.length() == sizeOf(sound)) return@withContext file
        writing.withLock {
            if (file.length() != sizeOf(sound)) {
                dirs.sounds.mkdirs()
                val temp = File(dirs.sounds, "${file.name}.tmp")
                WavWriter.write(temp, SoundSynth.render(sound), SoundSynth.SAMPLE_RATE)
                if (!temp.renameTo(file)) {
                    temp.delete()
                    throw IOException("Cannot store the sound ${sound.id}")
                }
            }
            file
        }
    }

    /**
     * [sound] as an audio asset named [displayName]. Its id is the sound's, so a project holds one
     * asset however many times the sound is used.
     */
    fun asset(sound: Sound, displayName: String, nowMillis: Long): MediaAsset = MediaAsset(
        id = "sound-${sound.id}",
        uri = OwnedMedia.soundUri(sound.id),
        kind = MediaKind.AUDIO,
        displayName = displayName,
        mimeType = MimeTypes.AUDIO_WAV,
        durationUs = sound.durationUs,
        hasAudio = true,
        sizeBytes = sizeOf(sound),
        importedAtMillis = nowMillis,
    )

    private fun sizeOf(sound: Sound): Long = WavWriter.sizeOf((sound.durationUs * SoundSynth.SAMPLE_RATE / 1_000_000).toInt())
}
