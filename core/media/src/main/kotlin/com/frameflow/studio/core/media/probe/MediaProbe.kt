package com.frameflow.studio.core.media.probe

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.media.store.visualKindOfMime
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Reads what a project needs to know about a photo or video, without changing it. */
interface MediaProbe {
    /**
     * Probes [uri]. [hint] is what the gallery already knows about it; the file itself wins where
     * the two disagree. Fails when the media cannot be opened or is not a usable photo or video.
     */
    suspend fun probe(uri: String, hint: DeviceMedia? = null): Result<MediaAsset>
}

class MediaProbeException(message: String, cause: Throwable? = null) : Exception(message, cause)

class AndroidMediaProbe @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val ids: IdGenerator,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MediaProbe {

    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun probe(uri: String, hint: DeviceMedia?): Result<MediaAsset> = withContext(io) {
        try {
            Result.success(probeNow(uri.toUri(), hint))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e as? MediaProbeException ?: MediaProbeException("Cannot read $uri", e))
        }
    }

    private fun probeNow(uri: Uri, hint: DeviceMedia?): MediaAsset {
        val kind = hint?.kind
            ?: visualKindOfMime(typeOf(uri))
            ?: sniffKind(uri)
            ?: throw MediaProbeException("Not a photo or video: $uri")
        val media = when (kind) {
            MediaKind.VIDEO -> readVideo(uri, hint)
            MediaKind.IMAGE -> readImage(uri, hint)
            MediaKind.AUDIO -> throw MediaProbeException("Audio cannot be imported here: $uri")
        }
        val openable by lazy { openableInfo(uri) }
        return MediaAsset(
            id = ids.newId(),
            uri = uri.toString(),
            kind = kind,
            displayName = hint?.displayName?.takeIf { it.isNotBlank() }
                ?: openable.name
                ?: uri.lastPathSegment
                ?: uri.toString(),
            mimeType = hint?.mimeType ?: media.mimeType,
            durationUs = media.durationUs,
            width = media.width,
            height = media.height,
            rotationDegrees = normalizedRotation(media.rotationDegrees),
            frameRate = media.frameRate,
            hasAudio = media.hasAudio,
            sizeBytes = hint?.sizeBytes?.takeIf { it > 0 } ?: openable.size ?: statSize(uri) ?: 0,
            dateTakenMillis = hint?.dateTakenMillis,
            importedAtMillis = clock.nowMillis(),
        )
    }

    private fun readVideo(uri: Uri, hint: DeviceMedia?): ProbedMedia {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun key(key: Int): String? = retriever.extractMetadata(key)
            val width = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: hint?.width ?: 0
            val height = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: hint?.height ?: 0
            val hasVideo = key(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" || (width > 0 && height > 0)
            if (!hasVideo) throw MediaProbeException("No picture in $uri")
            val durationMs = key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }
                ?: hint?.durationMs?.takeIf { it > 0 }
                ?: throw MediaProbeException("Unknown length: $uri")
            val tracks = readTracks(uri)
            return ProbedMedia(
                mimeType = key(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: typeOf(uri),
                durationUs = durationMs * 1_000,
                width = width,
                height = height,
                rotationDegrees = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                    ?: hint?.orientation
                    ?: 0,
                frameRate = tracks?.frameRate,
                hasAudio = tracks?.hasAudio == true || key(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
            )
        } finally {
            retriever.closeQuietly()
        }
    }

    private fun readTracks(uri: Uri): Tracks? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var frameRate: Float? = null
            var hasAudio = false
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") && frameRate == null -> frameRate = format.frameRateOrNull()
                    mime.startsWith("audio/") -> hasAudio = true
                }
            }
            Tracks(frameRate, hasAudio)
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun readImage(uri: Uri, hint: DeviceMedia?): ProbedMedia {
        val bounds = decodeBounds(uri)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw MediaProbeException("Not a readable photo: $uri")
        return ProbedMedia(
            mimeType = typeOf(uri) ?: bounds.outMimeType,
            durationUs = 0,
            width = bounds.outWidth,
            height = bounds.outHeight,
            rotationDegrees = exifRotation(uri) ?: hint?.orientation ?: 0,
            frameRate = null,
            hasAudio = false,
        )
    }

    private fun decodeBounds(uri: Uri): BitmapFactory.Options {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: throw MediaProbeException("Cannot open $uri")
        stream.use { BitmapFactory.decodeStream(it, null, options) }
        return options
    }

    private fun exifRotation(uri: Uri): Int? = try {
        resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees }
    } catch (_: IOException) {
        null
    }

    /** Photo or video, judged from the content itself when nothing names its type. */
    private fun sniffKind(uri: Uri): MediaKind? {
        val isPhoto = try {
            decodeBounds(uri).outWidth > 0
        } catch (_: Exception) {
            false
        }
        if (isPhoto) return MediaKind.IMAGE
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") MediaKind.VIDEO else null
        } catch (_: Exception) {
            null
        } finally {
            retriever.closeQuietly()
        }
    }

    private fun typeOf(uri: Uri): String? = try {
        resolver.getType(uri)
    } catch (_: Exception) {
        null
    }

    private fun openableInfo(uri: Uri): Openable = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use Openable(null, null)
            Openable(
                name = if (cursor.isNull(0)) null else cursor.getString(0)?.takeIf { it.isNotBlank() },
                size = if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it > 0 },
            )
        } ?: Openable(null, null)
    } catch (_: Exception) {
        Openable(null, null)
    }

    private fun statSize(uri: Uri): Long? = try {
        resolver.openFileDescriptor(uri, "r")?.use { it.statSize.takeIf { size -> size > 0 } }
    } catch (_: Exception) {
        null
    }

    private fun MediaFormat.frameRateOrNull(): Float? {
        if (!containsKey(MediaFormat.KEY_FRAME_RATE)) return null
        val rate = try {
            getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
        } catch (_: ClassCastException) {
            getFloat(MediaFormat.KEY_FRAME_RATE)
        }
        return rate.takeIf { it > 0f }
    }

    private fun MediaMetadataRetriever.closeQuietly() {
        try {
            release()
        } catch (_: Exception) {
            // Nothing to do: the retriever is being thrown away.
        }
    }

    private fun normalizedRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

    private class ProbedMedia(
        val mimeType: String?,
        val durationUs: Long,
        val width: Int,
        val height: Int,
        val rotationDegrees: Int,
        val frameRate: Float?,
        val hasAudio: Boolean,
    )

    private class Tracks(val frameRate: Float?, val hasAudio: Boolean)

    private class Openable(val name: String?, val size: Long?)
}
