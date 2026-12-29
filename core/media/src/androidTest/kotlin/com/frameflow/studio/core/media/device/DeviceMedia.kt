package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import java.io.File
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.TextRenderer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers

/** Renders compositions for real, as export will, and reads back what came out. */
@OptIn(UnstableApi::class)
internal object DeviceMedia {
    /**
     * How much longer than its sound a file of AAC may say it is: the encoder's start-up and
     * padding frames of 1024 samples (Android 16 counts them, 64 ms; earlier levels do not), up to
     * four frames at 44.1 kHz.
     */
    const val AAC_PADDING_US = 100_000L

    private const val EXPORT_TIMEOUT_S = 180L
    private const val DECODE_TIMEOUT_MS = 30_000L
    private const val SAMPLE_BUFFER_BYTES = 8 * 1024 * 1024

    /** A 4:3 project at 480p (640×480) holding [clips] of [asset] on its main track. */
    fun project(asset: MediaAsset, clips: List<Clip>): ProjectDocument = ProjectDocument(
        id = "device",
        name = "Device test",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio(4, 3), ResolutionPreset.P480, frameRate = 30),
        assets = listOf(asset),
        timeline = Timeline(listOf(Track(id = "main", kind = TrackKind.MAIN, clips = clips).packed())),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )

    /** The app's composition factory, with media the app owns found under this test's files. */
    fun factory(context: Context): CompositionFactory =
        CompositionFactory(BuiltInLutSource(), MediaLocator(directories(context)), TextRenderer(SystemFonts), Dispatchers.IO)

    /** Where the app keeps the media it makes, as the app lays it out. */
    fun directories(context: Context): MediaDirectories = MediaDirectories(
        projects = File(context.filesDir, "projects"),
        sounds = File(context.filesDir, "sounds"),
        fonts = File(context.filesDir, "fonts"),
        waveforms = File(context.cacheDir, "waveforms"),
        analysis = File(context.cacheDir, "analysis"),
        music = File(context.filesDir, "music"),
        art = File(context.filesDir, "assets"),
        templates = File(context.filesDir, "templates"),
        placeholders = File(context.cacheDir, "placeholders"),
    )

    /** The whole of [asset] as one clip. */
    fun wholeClip(asset: MediaAsset, id: String = "c1"): Clip =
        Clip(id = id, assetId = asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = asset.durationUs)

    fun export(context: Context, composition: Composition): File {
        val output = File.createTempFile("export", ".mp4", context.cacheDir)
        render(context, composition, output)
        return output
    }

    /** Renders [composition] into [output] as H.264 and AAC, at [videoBps] when given, on the main thread's looper. */
    fun render(context: Context, composition: Composition, output: File, videoBps: Int? = null) {
        output.delete()
        val done = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        Handler(Looper.getMainLooper()).post {
            try {
                val builder = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                if (videoBps != null) {
                    builder.setEncoderFactory(
                        DefaultEncoderFactory.Builder(context)
                            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(videoBps).build())
                            .build(),
                    )
                }
                builder
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            done.countDown()
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            failure.set(exportException)
                            done.countDown()
                        }
                    })
                    .build()
                    .start(composition, output.absolutePath)
            } catch (e: Exception) {
                failure.set(e)
                done.countDown()
            }
        }
        check(done.await(EXPORT_TIMEOUT_S, TimeUnit.SECONDS)) { "The export did not finish in $EXPORT_TIMEOUT_S s" }
        failure.get()?.let { throw AssertionError("The export failed", it) }
    }

    /** The length of the file's picture track. */
    fun durationUs(file: File): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val video = (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }
                ?: throw AssertionError("No picture in $file")
            return video.getLong(MediaFormat.KEY_DURATION)
        } finally {
            extractor.release()
        }
    }

    /** The format of the file's first track whose type starts with [typePrefix] ("video/" or "audio/"). */
    fun trackFormat(file: File, typePrefix: String): MediaFormat {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            return (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(typePrefix) }
                ?: throw AssertionError("No $typePrefix track in $file")
        } finally {
            extractor.release()
        }
    }

    /** How many pictures the file's video track holds, and how many bytes they take. */
    fun videoSamples(file: File): Pair<Int, Long> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val track = (0 until extractor.trackCount)
                .first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }
            extractor.selectTrack(track)
            val buffer = java.nio.ByteBuffer.allocate(SAMPLE_BUFFER_BYTES)
            var count = 0
            var bytes = 0L
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                count++
                bytes += size
                extractor.advance()
            }
            return count to bytes
        } finally {
            extractor.release()
        }
    }

    /** The file's pictures per second of its picture track. */
    fun framesPerSecond(file: File): Double = videoSamples(file).first * 1_000_000.0 / durationUs(file)

    /** The decoded picture closest to [timeUs]. */
    fun frameAt(file: File, timeUs: Long): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw AssertionError("No frame at $timeUs µs in $file")
        } finally {
            retriever.release()
        }
    }

    /** Loudness of the whole sound track: the root mean square of its samples, 0..1. */
    fun audioRms(file: File): Double {
        val pcm = decodePcm(file)
        check(pcm.mono.isNotEmpty()) { "The sound track decoded to nothing" }
        return sqrt(pcm.squares / pcm.values)
    }

    /** The decoded sound of [file], its channels averaged into one, from the time of its first sample. */
    fun decodePcm(file: File): Pcm {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.path)
            val track = (0 until extractor.trackCount)
                .firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
                ?: throw AssertionError("No sound in $file")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var startUs: Long? = null
            val mono = FloatList()
            var sumOfSquares = 0.0
            var count = 0L
            var inputDone = false
            val deadline = SystemClock.elapsedRealtime() + DECODE_TIMEOUT_MS
            while (true) {
                check(SystemClock.elapsedRealtime() < deadline) { "Decoding the sound took too long" }
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, 10_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    sampleRate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
                if (index < 0) continue
                val pcm = decoder.getOutputBuffer(index)!!
                pcm.position(info.offset)
                pcm.limit(info.offset + info.size)
                val samples = pcm.slice().order(ByteOrder.nativeOrder()).asShortBuffer()
                if (samples.hasRemaining() && startUs == null) startUs = info.presentationTimeUs
                while (samples.remaining() >= channels) {
                    var frame = 0.0
                    repeat(channels) {
                        val sample = samples.get() / 32_768.0
                        sumOfSquares += sample * sample
                        count++
                        frame += sample
                    }
                    mono.add((frame / channels).toFloat())
                }
                decoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            return Pcm(sampleRate, startUs ?: 0L, mono.toArray(), sumOfSquares, count)
        } finally {
            codec?.let {
                runCatching { it.stop() }
                it.release()
            }
            extractor.release()
        }
    }

    /**
     * Sound decoded to one channel at [sampleRate], starting at [startUs]. [squares] and [values]
     * sum over every channel before averaging, for loudness.
     */
    class Pcm(val sampleRate: Int, val startUs: Long, val mono: FloatArray, val squares: Double, val values: Long) {
        /** The level of a tone at [hz] from [fromUs] until [toUs], 0..1 of full scale (Goertzel). */
        fun toneLevel(hz: Double, fromUs: Long, toUs: Long): Double {
            fun index(timeUs: Long) = ((timeUs - startUs) * sampleRate / 1_000_000).toInt().coerceIn(0, mono.size)
            val from = index(fromUs)
            val to = index(toUs).coerceAtLeast(from)
            val n = to - from
            if (n == 0) return 0.0
            val k = 2 * cos(2 * PI * hz / sampleRate)
            var s1 = 0.0
            var s2 = 0.0
            for (i in from until to) {
                val s0 = mono[i] + k * s1 - s2
                s2 = s1
                s1 = s0
            }
            val power = (s1 * s1 + s2 * s2 - k * s1 * s2).coerceAtLeast(0.0)
            return (2 * sqrt(power) / n).coerceIn(0.0, 1.0)
        }
    }

    /** A growing list of floats, kept unboxed. */
    private class FloatList {
        private var values = FloatArray(1 shl 16)
        private var size = 0

        fun add(value: Float) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun toArray(): FloatArray = values.copyOf(size)
    }

    /** Colour names for the test picture, loose enough for video compression. */
    fun Bitmap.colourAt(xFraction: Float, yFraction: Float): String {
        val pixel = getPixel(
            (xFraction * width).toInt().coerceIn(0, width - 1),
            (yFraction * height).toInt().coerceIn(0, height - 1),
        )
        val (r, g, b) = Triple(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        return when {
            r > 150 && g < 90 && b < 90 -> "red"
            g > 150 && r < 90 && b < 90 -> "green"
            b > 150 && r < 90 && g < 90 -> "blue"
            r > 200 && g > 200 && b > 200 -> "white"
            r < 40 && g < 40 && b < 40 -> "black"
            else -> "rgb($r, $g, $b)"
        }
    }
}

/** [tookMs] of work on [footageUs] of footage, as seconds of work per minute of footage, to one decimal. */
fun secondsPerMinute(tookMs: Long, footageUs: Long): String = "%.1f".format(Locale.ROOT, tookMs / 1_000.0 * 60_000_000.0 / footageUs)
