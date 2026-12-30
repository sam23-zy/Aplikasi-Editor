package com.frameflow.studio.core.media.autoedit

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.analysis.FrameReader
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.analysis.IntFrame
import com.frameflow.studio.core.media.thumbnail.MediaBitmaps
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * The small pictures AI Auto Edit shows the AI: frames of a video, or a photo, upright, fitted in a
 * square and written as JPEG. Each is drawn again from decoded pixels, so nothing of the original
 * file (EXIF, place, date, camera) goes with it, and only one decoded frame is held at a time.
 */
class PictureWriter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sampler: FrameSampler,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /**
     * Each of [times] of [asset] (null: the photo itself) fitted in a [side]-pixel square and written
     * as JPEG at [quality] to the file [target] names for it. [onEach] hears every time once it has
     * been tried, written or not. Returns the times written; a time that cannot be read is left out
     * and leaves no file.
     */
    suspend fun write(
        asset: MediaAsset,
        times: List<Long?>,
        side: Int,
        quality: Int,
        onEach: (Long?) -> Unit = {},
        target: (Long?) -> File,
    ): Set<Long?> = withContext(io) {
        val written = linkedSetOf<Long?>()
        if (asset.kind == MediaKind.IMAGE) {
            val photo = MediaBitmaps.photo(context, asset.uri.toUri(), side, asset.rotationDegrees)
            try {
                for (atUs in times) {
                    ensureActive()
                    if (photo != null && save(photo, quality, target(atUs))) written += atUs
                    onEach(atUs)
                }
            } finally {
                photo?.recycle()
            }
        } else {
            val reader = open(asset)
            try {
                for (atUs in times) {
                    ensureActive()
                    val frame = if (reader != null && atUs != null) reader.exactFrame(atUs, side) else null
                    if (frame != null && save(frame, quality, target(atUs))) written += atUs
                    onEach(atUs)
                }
            } finally {
                reader?.close()
            }
        }
        written
    }

    private fun open(asset: MediaAsset): FrameReader? = try {
        sampler.open(asset.uri)
    } catch (e: IOException) {
        // Missing or unreadable: none of its pictures can be written.
        null
    }

    private fun save(frame: IntFrame, quality: Int, file: File): Boolean {
        val bitmap = Bitmap.createBitmap(frame.argb, frame.width, frame.height, Bitmap.Config.ARGB_8888)
        return try {
            save(bitmap, quality, file)
        } finally {
            bitmap.recycle()
        }
    }

    private fun save(bitmap: Bitmap, quality: Int, file: File): Boolean {
        val saved = try {
            file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        } catch (e: IOException) {
            false
        }
        if (!saved) file.delete()
        return saved
    }
}
