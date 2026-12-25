package com.frameflow.studio.core.ai.speech

import androidx.core.net.toUri
import com.frameflow.studio.core.media.audio.PcmDecoder

/** Hands over the 16-bit PCM of a file's sound. */
internal interface PcmSource {
    /** Decodes [uri]'s sound from [fromUs] until [toUs] into [sink]; false when it has no sound to read. */
    suspend fun decode(uri: String, fromUs: Long, toUs: Long, sink: PcmDecoder.Sink): Boolean
}

/** The phone's own decoders. */
internal class DecoderPcm(private val decoder: PcmDecoder) : PcmSource {
    override suspend fun decode(uri: String, fromUs: Long, toUs: Long, sink: PcmDecoder.Sink): Boolean =
        decoder.decode(uri.toUri(), fromUs, toUs, sink) == PcmDecoder.Result.DECODED
}
