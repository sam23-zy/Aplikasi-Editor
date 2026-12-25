package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.engine.OfflineVoice
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceMaker
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.engine.VoiceResult
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import kotlinx.coroutines.CompletableDeferred

/**
 * Offers [voiceList]; a voiceover gives [voiceoverResult], or by default a two-second project
 * recording named by the words; [toFileResult] says whether a file was written (with a few bytes
 * in it). [spoken] lists what was spoken or made, and [stops] and [releases] count those calls.
 * While [gate] is set, speaking waits on it, as speech does until it ends; while [voiceoverGate] is
 * set, making a voiceover waits on it.
 */
class FakeVoiceMaker : VoiceMaker {
    var voiceList = VoiceList(
        engineName = "Fake speech",
        voices = listOf(
            OfflineVoice("en-us-1", "en-US", "English (United States) 1"),
            OfflineVoice("ms-my-1", "ms-MY", "Malay (Malaysia) 1"),
        ),
    )
    var voiceoverResult: VoiceResult? = null
    var toFileResult = true
    var gate: CompletableDeferred<Unit>? = null
    var voiceoverGate: CompletableDeferred<Unit>? = null
    val spoken = mutableListOf<VoiceRequest>()
    var stops = 0
    var releases = 0
    var speaking = false
        private set
    private var made = 0

    override suspend fun voices(): VoiceList = voiceList

    override suspend fun speak(request: VoiceRequest) {
        spoken += request
        speaking = true
        try {
            gate?.await()
        } finally {
            speaking = false
        }
    }

    override fun stop() {
        stops++
        gate?.complete(Unit)
    }

    override suspend fun voiceover(projectId: String, request: VoiceRequest): VoiceResult {
        spoken += request
        voiceoverGate?.await()
        voiceoverResult?.let { return it }
        made++
        return VoiceResult.Made(
            MediaAsset(
                id = "voice$made",
                uri = OwnedMedia.projectUri("voiceover-voice$made.wav"),
                kind = MediaKind.AUDIO,
                displayName = request.text.trim().split(Regex("\\s+")).take(4).joinToString(" "),
                mimeType = "audio/wav",
                durationUs = 2_000_000,
                hasAudio = true,
            ),
        )
    }

    override suspend fun toFile(request: VoiceRequest, target: File): Boolean {
        spoken += request
        if (toFileResult) target.writeBytes(ByteArray(44))
        return toFileResult
    }

    override fun release() {
        releases++
    }
}
