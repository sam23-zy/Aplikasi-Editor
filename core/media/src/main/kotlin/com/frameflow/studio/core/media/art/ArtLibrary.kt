package com.frameflow.studio.core.media.art

import android.graphics.Bitmap
import android.net.Uri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.ArtSize
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The pictures the app draws, as PNG files made the first time each is needed (and again whenever
 * one is missing), and as media for a project. One picture is drawn at a time.
 */
@Singleton
class ArtLibrary @Inject constructor(
    private val dirs: MediaDirectories,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private val drawing = Mutex()

    /**
     * The file of the picture [uri] names, written in full (never half). Throws
     * IllegalArgumentException for a URI that names no picture the app draws, and IOException when
     * the picture cannot be stored.
     */
    suspend fun ensure(uri: String): File = withContext(io) {
        requireNotNull(ArtPainter.size(uri)) { "Not a picture the app draws: $uri" }
        val file = ArtFiles.file(dirs.art, uri)
        if (file.length() > 0) return@withContext file
        drawing.withLock {
            if (file.length() == 0L) {
                val bitmap = requireNotNull(ArtPainter.draw(uri)) { "Not a picture the app draws: $uri" }
                try {
                    store(bitmap, dirs.art, file)
                } finally {
                    bitmap.recycle()
                }
            }
            file
        }
    }

    /**
     * The picture [uri] names as a photo asset called [displayName]: a PNG of its size. Its id comes
     * from the URI, so a project holds one asset however often the picture is used. Null for a URI
     * that names no picture the app draws.
     */
    fun asset(uri: String, displayName: String, nowMillis: Long): MediaAsset? {
        val size = ArtPainter.size(uri) ?: return null
        return MediaAsset(
            id = "art-${ArtFiles.nameOf(uri)}",
            uri = uri,
            kind = MediaKind.IMAGE,
            displayName = displayName,
            mimeType = PNG,
            width = size.width,
            height = size.height,
            importedAtMillis = nowMillis,
        )
    }

    /** The numbered placeholder for template slot [slot] at [size], as a file in the placeholder cache. */
    suspend fun placeholder(slot: Int, size: ArtSize, nowMillis: Long): MediaAsset = withContext(io) {
        val file = File(dirs.placeholders, "slot-$slot-${size.width}x${size.height}-v${ArtFiles.VERSION}.png")
        if (file.length() == 0L) {
            drawing.withLock {
                if (file.length() == 0L) {
                    val bitmap = PlaceholderArt.draw(slot, size)
                    try {
                        store(bitmap, dirs.placeholders, file)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
        MediaAsset(
            id = "placeholder-$slot",
            uri = Uri.fromFile(file).toString(),
            kind = MediaKind.IMAGE,
            displayName = slot.toString(),
            mimeType = PNG,
            width = size.width,
            height = size.height,
            importedAtMillis = nowMillis,
        )
    }

    /** Writes [bitmap] as a PNG to a temporary file in [dir], then renames it to [file]. */
    private fun store(bitmap: Bitmap, dir: File, file: File) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot make the folder for ${file.name}")
        val temp = File(dir, "${file.name}.tmp")
        val written = try {
            FileOutputStream(temp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: IOException) {
            temp.delete()
            throw e
        }
        if (!written || !temp.renameTo(file)) {
            temp.delete()
            throw IOException("Cannot store ${file.name}")
        }
    }

    private companion object {
        const val PNG = "image/png"
    }
}
