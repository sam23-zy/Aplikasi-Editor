package com.frameflow.studio.core.media.edit

import kotlin.math.roundToInt

/** The sums of a reversed sound track: its channels, length, bitrate and samples. */
internal object ReverseSound {
    /** AAC-LC's own rate for music; lower sample rates get less, as AAC allows. */
    const val MAX_BPS = 192_000
    private const val BITS_PER_SAMPLE = 4

    /** Mono stays mono; anything with more channels becomes stereo. */
    fun channelsOut(channels: Int): Int = channels.coerceIn(1, 2)

    /** The sample frames in [fromUs, toUs) at [sampleRate]. */
    fun framesIn(fromUs: Long, toUs: Long, sampleRate: Int): Int = ((toUs - fromUs) * sampleRate / 1_000_000).toInt()

    fun bitrate(sampleRate: Int, channels: Int): Int = minOf(MAX_BPS, sampleRate * channels * BITS_PER_SAMPLE)

    /** 16-bit samples, [channels] to a frame, gathered in order and handed back last first. */
    class Pcm(val channels: Int) {
        private var data = ShortArray(INITIAL_SAMPLES)

        var frames = 0
            private set

        /** Adds the first [count] of [samples], [channels] to a frame; other channel counts are mixed to this one's. */
        fun append(samples: ShortArray, count: Int, channels: Int) {
            val added = count / channels
            room((frames + added) * this.channels)
            if (channels == this.channels) {
                System.arraycopy(samples, 0, data, frames * channels, added * channels)
            } else {
                for (f in 0 until added) mix(samples, f * channels, channels, (frames + f) * this.channels)
            }
            frames += added
        }

        /**
         * [frames] frames, the last gathered first, as if the gathered sound started [frames]
         * frames before its end: what is missing is silence at the start, and what is past it is
         * left out.
         */
        fun reversed(frames: Int): ShortArray {
            val out = ShortArray(frames * channels)
            for (j in 0 until frames) {
                val i = frames - 1 - j
                if (i < this.frames) System.arraycopy(data, i * channels, out, j * channels, channels)
            }
            return out
        }

        private fun mix(samples: ShortArray, from: Int, channels: Int, to: Int) {
            var left: Double
            var right: Double
            when (channels) {
                1 -> {
                    left = samples[from].toDouble()
                    right = left
                }
                2 -> {
                    left = samples[from].toDouble()
                    right = samples[from + 1].toDouble()
                }
                else -> {
                    // The other channels go half to each side, and the whole is scaled to never get louder.
                    var shared = 0.0
                    for (c in 2 until channels) shared += samples[from + c] / 2.0
                    val scale = 1.0 + (channels - 2) / 2.0
                    left = (samples[from] + shared) / scale
                    right = (samples[from + 1] + shared) / scale
                }
            }
            if (this.channels == 1) {
                data[to] = clamp((left + right) / 2)
            } else {
                data[to] = clamp(left)
                data[to + 1] = clamp(right)
            }
        }

        private fun room(samples: Int) {
            if (samples > data.size) data = data.copyOf(maxOf(samples, data.size * 2))
        }

        private fun clamp(value: Double): Short = value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private const val INITIAL_SAMPLES = 1 shl 16
}
