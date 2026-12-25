package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.audio.WavWriter
import java.io.File
import java.io.IOException

/** A sound window written for speech recognition; [startUs] is from the start of the range it was cut from. */
data class WavWindow(val file: File, val startUs: Long)

/**
 * Turns a stretch of a file's sound into 16 kHz mono 16-bit WAVs, [windowUs] long at most, for
 * speech recognition. Each window is streamed to its file, so a long one is never held whole.
 */
class SpeechAudio internal constructor(private val pcm: PcmSource, val windowUs: Long = WINDOW_US) {
    init {
        require(windowUs >= 1_000_000) { "Windows of at least a second" }
    }

    /**
     * The sound of [uri] from [fromUs] until [toUs], cut into windows written to [dir]: null when it
     * cannot be read. Throws [IOException] when a window cannot be written; the files written are
     * then deleted, as they are when the job is cancelled.
     */
    suspend fun windows(uri: String, fromUs: Long, toUs: Long, dir: File, onProgress: (Float) -> Unit): List<WavWindow>? {
        if (toUs <= fromUs) return emptyList()
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot make $dir")
        val writer = WindowWriter(dir, expected = (toUs - fromUs) * OUTPUT_RATE / 1_000_000, onProgress)
        try {
            val read = pcm.decode(uri, fromUs, toUs) { samples, count, sampleRate, channels -> writer.accept(samples, count, sampleRate, channels) }
            writer.finish()
            if (!read) {
                writer.discard()
                return null
            }
            onProgress(1f)
            return writer.windows
        } catch (e: Throwable) {
            writer.discard()
            throw e
        }
    }

    /** Resamples what arrives and writes it into windows, starting a new one when the last is full. */
    private inner class WindowWriter(private val dir: File, private val expected: Long, private val onProgress: (Float) -> Unit) {
        val windows = mutableListOf<WavWindow>()
        private val perWindow = windowUs * OUTPUT_RATE / 1_000_000
        private var resampler: MonoResampler? = null
        private var format: Pair<Int, Int>? = null
        private var stream: WavWriter.Stream? = null
        private var total = 0L

        /** The first write that failed; PcmDecoder would take a failure thrown here for missing sound. */
        private var failure: IOException? = null

        fun accept(samples: ShortArray, count: Int, sampleRate: Int, channels: Int) {
            if (failure != null) return
            try {
                if (format != sampleRate to channels) {
                    resampler?.let { take(it.finish()) }
                    resampler = MonoResampler(sampleRate, channels)
                    format = sampleRate to channels
                }
                take(resampler!!.push(samples, count))
            } catch (e: IOException) {
                failure = e
            }
        }

        fun finish() {
            failure?.let { throw it }
            resampler?.let { take(it.finish()) }
            resampler = null
            stream?.close()
            stream = null
        }

        fun discard() {
            runCatching { stream?.close() }
            stream = null
            windows.forEach { it.file.delete() }
        }

        private fun take(out: ShortArray) {
            var at = 0
            while (at < out.size) {
                val current = stream ?: open()
                val inWindow = current.samples
                // The rest stays in this window when it fits with at most a short tail over.
                val room = if (inWindow + (expected - total) <= perWindow + MIN_TAIL) Long.MAX_VALUE else perWindow - inWindow
                val n = minOf((out.size - at).toLong(), room).toInt()
                current.write(out, at, n)
                at += n
                total += n
                if (current.samples >= perWindow && room != Long.MAX_VALUE) {
                    current.close()
                    stream = null
                }
            }
            if (expected > 0) onProgress((total.toFloat() / expected).coerceIn(0f, 1f))
        }

        private fun open(): WavWriter.Stream {
            val file = File.createTempFile("window-", ".wav", dir)
            windows += WavWindow(file, startUs = total * 1_000_000 / OUTPUT_RATE)
            return WavWriter.open(file, OUTPUT_RATE).also { stream = it }
        }
    }

    companion object {
        /** Ten minutes a window. */
        const val WINDOW_US = 600_000_000L

        private const val OUTPUT_RATE = MonoResampler.OUTPUT_RATE

        /** A tenth of a second: less than this at the end joins the window before. */
        private const val MIN_TAIL = OUTPUT_RATE / 10L
    }
}
