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

/** Reads what a project needs to know about a photo, video or sound file, without changing it. */
interface MediaProbe {
    /**
     * Probes [uri]. [hint] is what the gallery already knows about it; the file itself wins where
     * the two disagree. Fails when the media cannot be opened or is not a usable photo, video or
     * sound.
     */
    suspend fun probe(uri: String, hint: DeviceMedia? = null): Result<MediaAsset>
}

open class MediaProbeException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A sound whose every audio track is in a format no decoder on this phone plays, named as people know it. */
class UnsupportedSoundFormatException(val formatName: String) : MediaProbeException("No decoder for $formatName")

class AndroidMediaProbe @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val ids: IdGenerator,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    private val audioDecoders: AudioDecoders = DeviceAudioDecoders(),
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
            ?: kindOfMime(typeOf(uri))
            ?: sniffKind(uri)
            ?: throw MediaProbeException("Not a photo, video or sound: $uri")
        val media = when (kind) {
            MediaKind.VIDEO -> readVideo(uri, hint)
            MediaKind.IMAGE -> readImage(uri, hint)
            MediaKind.AUDIO -> readAudio(uri)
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

    /** A sound file: it must hold an audio track; its length comes from the file, else from that track. */
    private fun readAudio(uri: Uri): ProbedMedia {
        val tracks = readTracks(uri)
        tracks?.let(::refuseUndecodableSound)
        val retriever = MediaMetadataRetriever()
        try {
            val keys = try {
                retriever.setDataSource(context, uri)
                retriever
            } catch (_: Exception) {
                null
            }
            fun key(key: Int): String? = keys?.extractMetadata(key)
            val hasSound = tracks?.hasAudio == true || key(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            if (!hasSound) throw MediaProbeException("No sound in $uri")
            val durationUs = key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }?.let { it * 1_000 }
                ?: tracks?.audioDurationUs?.takeIf { it > 0 }
                ?: throw MediaProbeException("Unknown length: $uri")
            return ProbedMedia(
                mimeType = key(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: typeOf(uri),
                durationUs = durationUs,
                width = 0,
                height = 0,
                rotationDegrees = 0,
                frameRate = null,
                hasAudio = true,
            )
        } finally {
            retriever.closeQuietly()
        }
    }

    /** A sound none of whose audio tracks this phone can decode is refused, naming the first track's format. */
    private fun refuseUndecodableSound(tracks: Tracks) {
        val formats = tracks.audioFormats
        if (formats.isEmpty() || formats.any(audioDecoders::canDecode)) return
        throw UnsupportedSoundFormatException(SoundFormats.displayName(formats.first().getString(MediaFormat.KEY_MIME).orEmpty()))
    }

    private fun readTracks(uri: Uri): Tracks? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var frameRate: Float? = null
            var hasVideo = false
            var hasAudio = false
            var audioDurationUs: Long? = null
            val audioFormats = mutableListOf<MediaFormat>()
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") -> {
                        hasVideo = true
                        if (frameRate == null) frameRate = format.frameRateOrNull()
                    }
                    mime.startsWith("audio/") -> {
                        hasAudio = true
                        audioFormats += format
                        if (audioDurationUs == null && format.containsKey(MediaFormat.KEY_DURATION)) {
                            audioDurationUs = format.getLong(MediaFormat.KEY_DURATION)
                        }
                    }
                }
            }
            Tracks(frameRate, hasVideo, hasAudio, audioDurationUs, audioFormats)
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

    /** Photo, video or sound, judged from the content itself when nothing names its type: sound has an audio track and no picture. */
    private fun sniffKind(uri: Uri): MediaKind? {
        val isPhoto = try {
            decodeBounds(uri).outWidth > 0
        } catch (_: Exception) {
            false
        }
        if (isPhoto) return MediaKind.IMAGE
        val tracks = readTracks(uri)
        val retriever = MediaMetadataRetriever()
        val (hasVideo, hasAudio) = try {
            retriever.setDataSource(context, uri)
            (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") to
                (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
        } catch (_: Exception) {
            false to false
        } finally {
            retriever.closeQuietly()
        }
        return when {
            hasVideo || tracks?.hasVideo == true -> MediaKind.VIDEO
            hasAudio || tracks?.hasAudio == true -> MediaKind.AUDIO
            else -> null
        }
    }

    private fun kindOfMime(mimeType: String?): MediaKind? =
        visualKindOfMime(mimeType) ?: MediaKind.AUDIO.takeIf { mimeType?.startsWith("audio/") == true }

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

    private class Tracks(
    val frameRate: Float?,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val audioDurationUs: Long?,
    val audioFormats: List<MediaFormat>,
)

    private class Openable(val name: String?, val size: Long?)
}
