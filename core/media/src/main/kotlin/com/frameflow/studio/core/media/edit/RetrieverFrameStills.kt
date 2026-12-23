package com.frameflow.studio.core.media.edit

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import android.system.ErrnoException
import android.system.OsConstants
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Takes the exact frame with [MediaMetadataRetriever], which returns frames upright, at full size
 * and in ARGB_8888 from Android 11, where the caller can ask for it, and writes it as a PNG: first to
 * `<name>.part`, renamed when complete, so a half-written picture never has the final name.
 */
class RetrieverFrameStills @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val locator: MediaLocator,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : FrameStills {

    override suspend fun still(projectId: String, asset: MediaAsset, sourceUs: Long, newAssetId: String): MediaAsset = withContext(io) {
        val frame = frameOf(locator.uriOf(asset, projectId).toUri(), sourceUs)
        try {
            val file = locator.newProjectFile(projectId, PREFIX, EXTENSION, newAssetId)
            write(frame, file)
            try {
                ensureActive()
            } catch (e: CancellationException) {
                // Nobody will use it.
                file.delete()
                throw e
            }
            MediaAsset(
                id = newAssetId,
                uri = OwnedMedia.projectUri(file.name),
                kind = MediaKind.IMAGE,
                displayName = file.name,
                mimeType = MIME_TYPE,
                width = frame.width,
                height = frame.height,
                sizeBytes = file.length(),
                importedAtMillis = clock.nowMillis(),
            )
        } finally {
            frame.recycle()
        }
    }

    private fun frameOf(uri: Uri, sourceUs: Long): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val params = MediaMetadataRetriever.BitmapParams().apply { preferredConfig = Bitmap.Config.ARGB_8888 }
                retriever.getFrameAtTime(sourceUs, MediaMetadataRetriever.OPTION_CLOSEST, params)
            } else {
                // The platform picks the pixel format here; it may be 16-bit on some versions.
                retriever.getFrameAtTime(sourceUs, MediaMetadataRetriever.OPTION_CLOSEST)
            }
            return frame ?: throw FreezeException(FreezeException.Reason.SOURCE_UNREADABLE)
        } catch (e: FreezeException) {
            throw e
        } catch (e: Exception) {
            // The retriever reports a file it cannot open or decode with runtime exceptions.
            throw FreezeException(FreezeException.Reason.SOURCE_UNREADABLE, e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Being thrown away.
            }
        }
    }

    private fun write(frame: Bitmap, file: File) {
        val part = File(file.parentFile, file.name + PART)
        try {
            val stream = WatchedStream(FileOutputStream(part))
            val compressed = stream.use { frame.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            // A failed write shows as compress returning false; the stream saw why.
            stream.failure?.let { throw it }
            if (!compressed) throw IOException("The picture was not encoded")
            if (!part.renameTo(file)) throw IOException("The picture could not take its name")
        } catch (e: IOException) {
            part.delete()
            val reason = if (isOutOfSpace(e)) FreezeException.Reason.NO_SPACE else FreezeException.Reason.WRITE_FAILED
            throw FreezeException(reason, e)
        }
    }

    /** Passes writes through, keeping the first failure, which [Bitmap.compress] would hide. */
    private class WatchedStream(out: OutputStream) : FilterOutputStream(out) {
        var failure: IOException? = null
            private set

        override fun write(b: Int) = watch { out.write(b) }

        override fun write(b: ByteArray, off: Int, len: Int) = watch { out.write(b, off, len) }

        private inline fun watch(write: () -> Unit) {
            try {
                write()
            } catch (e: IOException) {
                if (failure == null) failure = e
                throw e
            }
        }
    }

    private companion object {
        const val PREFIX = "freeze"
        const val EXTENSION = "png"
        const val PART = ".part"
        const val MIME_TYPE = "image/png"

        /** PNG ignores it; lossless at any value. */
        const val PNG_QUALITY = 100

        fun isOutOfSpace(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any {
            it is ErrnoException && it.errno == OsConstants.ENOSPC || it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m }
        }
    }
}
