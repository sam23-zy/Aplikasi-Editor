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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt

/** Renders compositions for real, as export will, and reads back what came out. */
@OptIn(UnstableApi::class)
internal object DeviceMedia {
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

    /** The whole of [asset] as one clip. */
    fun wholeClip(asset: MediaAsset, id: String = "c1"): Clip =
        Clip(id = id, assetId = asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = asset.durationUs)

    fun export(context: Context, composition: Composition): File {
        val output = File.createTempFile("export", ".mp4", context.cacheDir)
        render(context, composition, output)
        return output
    }

    /** Writes [composition] to [output] as H.264 video and AAC sound, on the main thread's looper. */
    /** Renders [composition] into [output] as H.264 and AAC, at [videoBps] when given. */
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
                if (index < 0) continue
                val pcm = decoder.getOutputBuffer(index)!!
                pcm.position(info.offset)
                pcm.limit(info.offset + info.size)
                val samples = pcm.slice().order(ByteOrder.nativeOrder()).asShortBuffer()
                while (samples.hasRemaining()) {
                    val sample = samples.get() / 32_768.0
                    sumOfSquares += sample * sample
                    count++
                }
                decoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            check(count > 0) { "The sound track decoded to nothing" }
            return sqrt(sumOfSquares / count)
        } finally {
            codec?.let {
                runCatching { it.stop() }
                it.release()
            }
            extractor.release()
        }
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
