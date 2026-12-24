package com.frameflow.studio.core.media.analysis

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.net.toUri
import com.frameflow.studio.core.autoedit.analysis.SampleTimes
import com.frameflow.studio.core.media.thumbnail.MediaBitmaps
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import java.io.IOException
import javax.inject.Inject

/** A frame's pixels as ARGB, row by row. The bitmap it came from is already recycled. */
class IntFrame(val argb: IntArray, val width: Int, val height: Int)

/** Reads frames of one video, upright; close it when done. */
interface FrameReader : Closeable {
    /** The key frame nearest [atUs], fitted into a [widthPx] square; null when it cannot be read. */
    fun keyFrame(atUs: Long, widthPx: Int): IntFrame?

    /** The frame shown at [atUs], decoded on from the key frame before it, fitted into a [widthPx] square. */
    fun exactFrame(atUs: Long, widthPx: Int): IntFrame?
}

/**
 * Finds and reads the frames that Auto Edit and Scenes measure, with the phone's own decoders.
 * Blocking: call it off the main thread.
 */
class FrameSampler @Inject constructor(@param:ApplicationContext private val context: Context) {

    /**
     * Key-frame times of [uri]'s video: the key frame nearest each of [SampleTimes.MAX_KEY_FRAMES]
     * evenly spaced moments, in order. The extractor only seeks; no sample is handed over, and
     * a long video costs no more than a short one. Empty when there is no video to read.
     */
    fun keyFrameTimes(uri: String): List<Long> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri.toUri(), null)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")
            } ?: return emptyList()
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val probes = if (durationUs > 0) SampleTimes.MAX_KEY_FRAMES else 1
            val found = sortedSetOf<Long>()
            for (i in 0 until probes) {
                extractor.seekTo(durationUs * i / probes, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val atUs = extractor.sampleTime
                if (atUs >= 0 && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) found += atUs
            }
            return found.toList()
        } catch (e: Exception) {
            // Missing, unreadable, or not media at all: there is nothing to list.
            return emptyList()
        } finally {
            extractor.release()
        }
    }

    /** A reader of [uri]'s frames. Throws [IOException] when the file cannot be opened. */
    fun open(uri: String): FrameReader {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri.toUri())
        } catch (e: Exception) {
            // The retriever reports a missing or unreadable file with runtime exceptions.
            release(retriever)
            throw IOException("Cannot open $uri", e)
        }
        return RetrieverFrameReader(retriever)
    }

    private class RetrieverFrameReader(private val retriever: MediaMetadataRetriever) : FrameReader {
        override fun keyFrame(atUs: Long, widthPx: Int): IntFrame? = read(atUs, widthPx, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

        override fun exactFrame(atUs: Long, widthPx: Int): IntFrame? = read(atUs, widthPx, MediaMetadataRetriever.OPTION_CLOSEST)

        private fun read(atUs: Long, widthPx: Int, option: Int): IntFrame? {
            val bitmap = try {
                val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(atUs, option, widthPx, widthPx)
                } else {
                    // API 26 has no scaled frames: take the frame and scale it here.
                    retriever.getFrameAtTime(atUs, option)
                }
                frame?.let { MediaBitmaps.fitAndRotate(it, widthPx, rotationDegrees = 0) }
            } catch (e: Exception) {
                // A frame the decoder could not give.
                null
            } ?: return null
            return bitmap.toIntFrame()
        }

        override fun close() {
            release(retriever)
        }
    }

    internal companion object {
        /** [this] as pixels; the bitmap is recycled. */
        fun Bitmap.toIntFrame(): IntFrame = try {
            val argb = IntArray(width * height)
            getPixels(argb, 0, width, 0, 0, width, height)
            IntFrame(argb, width, height)
        } finally {
            recycle()
        }

        fun release(retriever: MediaMetadataRetriever) {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Being thrown away.
            }
        }
    }
}
