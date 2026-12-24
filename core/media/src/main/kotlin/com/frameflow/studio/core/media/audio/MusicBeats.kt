package com.frameflow.studio.core.media.audio

import android.content.Context
import androidx.core.net.toUri
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.beat.BeatTracker
import com.frameflow.studio.core.autoedit.beat.OnsetEnvelope
import com.frameflow.studio.core.autoedit.beat.OnsetEnvelopeBuilder
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.model.MediaAsset
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** The beat of the person's own music, found on the phone. */
interface MusicBeats {
    /** [asset]'s beat, from its first 4 minutes; null when its sound cannot be decoded. Cancelling stops it. */
    suspend fun grid(asset: MediaAsset): BeatGrid?
}

/** Decodes the sound with the phone's decoders and streams it, mono near 22 050 Hz, into the [BeatTracker]; kept in the [AnalysisCache]. */
class DecodingMusicBeats @Inject constructor(
    @ApplicationContext context: Context,
    private val cache: AnalysisCache,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MusicBeats {
    private val decoder = PcmDecoder(context)

    override suspend fun grid(asset: MediaAsset): BeatGrid? = withContext(io) {
        val key = cache.beatsKeyOf(asset)
        cache.getBeats(key)?.let { return@withContext it }
        val input = BeatInput()
        val result = decoder.decode(asset.uri.toUri(), 0, LIMIT_US) { samples, count, rate, channels -> input.accept(samples, count, rate, channels) }
        val envelope = input.finish()
        if (result != PcmDecoder.Result.DECODED || envelope == null) return@withContext null
        BeatTracker.track(envelope).also { cache.putBeats(key, it) }
    }

    private companion object {
        const val LIMIT_US = 240_000_000L
    }
}

/**
 * Sound as the beat tracker hears it: interleaved 16-bit frames mixed to mono, and every
 * [factorFor] frames averaged into one, so the rate is the nearest to 22 050 Hz from above by a
 * whole factor. The values go into an [OnsetEnvelopeBuilder] as they come, so memory stays flat.
 * The first block sets the rate and channels; a later block in another format is not followed.
 */
internal class BeatInput {
    private var rate = 0
    private var channels = 0
    private var factor = 1
    private var builder: OnsetEnvelopeBuilder? = null
    private var sum = 0f
    private var summed = 0
    private val values = FloatArray(BLOCK)
    private var filled = 0

    fun accept(samples: ShortArray, count: Int, sampleRate: Int, channels: Int) {
        val builder = builder ?: start(sampleRate, channels) ?: return
        if (sampleRate != rate || channels != this.channels) return
        var index = 0
        while (index + channels <= count) {
            var frame = 0f
            for (channel in 0 until channels) frame += samples[index + channel]
            index += channels
            sum += frame / channels / FULL_SCALE
            if (++summed == factor) {
                values[filled++] = sum / factor
                sum = 0f
                summed = 0
                if (filled == values.size) {
                    builder.accept(values, filled)
                    filled = 0
                }
            }
        }
    }

    /** The onsets heard; null when no sound came. */
    fun finish(): OnsetEnvelope? {
        val builder = builder ?: return null
        if (filled > 0) builder.accept(values, filled)
        filled = 0
        return builder.finish()
    }

    private fun start(sampleRate: Int, channels: Int): OnsetEnvelopeBuilder? {
        if (sampleRate <= 0 || channels <= 0) return null
        rate = sampleRate
        this.channels = channels
        factor = factorFor(sampleRate)
        return OnsetEnvelopeBuilder(sampleRate / factor).also { builder = it }
    }

    companion object {
        private const val TARGET_RATE = 22_050
        private const val BLOCK = 4_096
        private const val FULL_SCALE = 32_768f

        fun factorFor(sampleRate: Int): Int = max(1, sampleRate / TARGET_RATE)
    }
}
