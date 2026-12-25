package com.frameflow.studio.core.ai.voice

import android.content.Context
import android.net.Uri
import android.speech.tts.Voice
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceMaker
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.engine.VoiceResult
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Speaks with the phone's offline text-to-speech voices, aloud or into WAV files. A voiceover is
 * written beside the project's other files as `voiceover-<id>.wav`; nothing is left under its name
 * unless the whole file was written and reads as sound.
 */
@Singleton
class AndroidVoiceMaker internal constructor(
    private val synthesizer: Synthesizer,
    private val locator: MediaLocator,
    private val probe: MediaProbe,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val ids: IdGenerator,
) : VoiceMaker {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        locator: MediaLocator,
        probe: MediaProbe,
        @IoDispatcher io: CoroutineDispatcher,
        ids: IdGenerator,
    ) : this(AndroidSynthesizer(context), locator, probe, io, ids)

    override suspend fun voices(): VoiceList = withContext(io) {
        if (!synthesizer.open()) {
            VoiceList(engineName = null, voices = emptyList())
        } else {
            VoiceList(synthesizer.engineName, VoiceChoice.offline(synthesizer.voices()))
        }
    }

    override suspend fun speak(request: VoiceRequest) {
        requireValid(request)
        withContext(io) {
            val voice = voiceFor(request) ?: return@withContext
            synthesizer.speak(request.text.trim(), voice, request.speed, request.pitch)
        }
    }

    override fun stop() = synthesizer.stop()

    override suspend fun voiceover(projectId: String, request: VoiceRequest): VoiceResult {
        requireValid(request)
        return withContext(io) {
            val voice = voiceFor(request) ?: return@withContext VoiceResult.Failed(AiFailure.ENGINE_UNAVAILABLE)
            val (id, file) = freeFile(projectId) ?: return@withContext VoiceResult.Failed(AiFailure.NO_SPACE)
            val part = File(file.path + PART)
            try {
                val written = synthesizer.toFile(request.text.trim(), voice, request.speed, request.pitch, part)
                if (!written || !part.renameTo(file)) return@withContext VoiceResult.Failed(AiFailure.ENGINE_FAILED)
                val asset = probe.probe(Uri.fromFile(file).toString()).getOrNull()?.takeIf { it.kind == MediaKind.AUDIO && it.durationUs > 0 }
                if (asset == null) {
                    file.delete()
                    return@withContext VoiceResult.Failed(AiFailure.ENGINE_FAILED)
                }
                VoiceResult.Made(asset.copy(id = id, uri = OwnedMedia.projectUri(file.name), displayName = VoiceChoice.title(request.text)))
            } catch (e: CancellationException) {
                file.delete()
                throw e
            } catch (e: IOException) {
                file.delete()
                VoiceResult.Failed(AiFailure.NO_SPACE)
            } finally {
                part.delete()
            }
        }
    }

    override suspend fun toFile(request: VoiceRequest, target: File): Boolean {
        requireValid(request)
        return withContext(io) {
            val voice = voiceFor(request) ?: return@withContext false
            val written = try {
                synthesizer.toFile(request.text.trim(), voice, request.speed, request.pitch, target)
            } catch (e: CancellationException) {
                target.delete()
                throw e
            }
            if (!written) target.delete()
            written
        }
    }

    override fun release() = synthesizer.shutdown()

    private fun requireValid(request: VoiceRequest) {
        require(request.isValid) { "Words of 1 to ${VoiceRequest.MAX_TEXT} characters, speed and pitch ${VoiceRequest.MIN_RATE} to ${VoiceRequest.MAX_RATE}" }
    }

    /** The offline voice [request] names; null when the engine does not start or no longer has it. */
    private suspend fun voiceFor(request: VoiceRequest): Voice? {
        if (!synthesizer.open()) return null
        return synthesizer.voices().firstOrNull { it.name == request.voiceId && VoiceChoice.isOffline(it) }
    }

    /** A new id and a voiceover file for it that no file has; null when the folder cannot be made. */
    private fun freeFile(projectId: String): Pair<String, File>? {
        repeat(NAME_TRIES) {
            val id = ids.newId()
            val file = try {
                locator.newProjectFile(projectId, PREFIX, EXTENSION, id)
            } catch (e: IllegalArgumentException) {
                return@repeat
            }
            if (!file.parentFile!!.isDirectory) return null
            if (!file.exists() && !File(file.path + PART).exists()) return id to file
        }
        return null
    }

    private companion object {
        const val PREFIX = "voiceover"
        const val EXTENSION = "wav"
        const val PART = ".part"
        const val NAME_TRIES = 5
    }
}
