package com.frameflow.studio.core.ai.autoedit

import android.content.Context
import androidx.core.net.toUri
import com.frameflow.studio.core.ai.speech.MonoResampler
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.audio.AdtsAacWriter
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.model.MediaAsset
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * A clip's sound as AI Auto Edit sends it: decoded, mixed to mono, resampled to 16 kHz and encoded
 * as AAC-LC at 24 kbit/s in ADTS frames, about 180 KB a minute. It is streamed from the clip to the
 * file, so a long clip is never held whole.
 */
class ClipSoundWriter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /** [asset]'s sound written to [target]; false, with nothing left there, when it cannot be read or written. */
    suspend fun write(asset: MediaAsset, target: File): Boolean = withContext(io) {
        var written = false
        try {
            target.outputStream().buffered().use { stream ->
                AdtsAacWriter(stream, MonoResampler.OUTPUT_RATE, channels = 1, bitrate = BITRATE).use { writer ->
                    val mono = Mono(writer)
                    // A block that fails to encode throws out of the sink, which ends the decoding with no sound.
                    val result = PcmDecoder(context).decode(asset.uri.toUri()) { samples, count, sampleRate, channels ->
                        mono.accept(samples, count, sampleRate, channels)
                    }
                    if (result == PcmDecoder.Result.DECODED) {
                        mono.finish()
                        if (writer.durationUs > 0) {
                            writer.finish()
                            written = true
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No encoder, a file that cannot be written, or a sound the resampler cannot take.
            written = false
        } finally {
            if (!written) target.delete()
        }
        written
    }

    /** Mixes what arrives to mono at 16 kHz, starting again when the decoder's format changes. */
    private class Mono(private val writer: AdtsAacWriter) {
        private var resampler: MonoResampler? = null
        private var format: Pair<Int, Int>? = null

        fun accept(samples: ShortArray, count: Int, sampleRate: Int, channels: Int) {
            if (format != sampleRate to channels) {
                finish()
                resampler = MonoResampler(sampleRate, channels)
                format = sampleRate to channels
            }
            take(checkNotNull(resampler).push(samples, count))
        }

        fun finish() {
            resampler?.let { take(it.finish()) }
            resampler = null
        }

        private fun take(out: ShortArray) {
            if (out.isNotEmpty()) writer.write(out, out.size)
        }
    }

    private companion object {
        const val BITRATE = 24_000
    }
}
