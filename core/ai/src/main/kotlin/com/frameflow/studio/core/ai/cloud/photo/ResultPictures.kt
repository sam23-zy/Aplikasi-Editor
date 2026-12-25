package com.frameflow.studio.core.ai.cloud.photo

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Moves a finished photo result into a project as one of its own pictures. */
class ResultPictures @Inject constructor(
    private val locator: MediaLocator,
    private val clock: Clock,
    private val ids: IdGenerator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /**
     * [file] (a PNG in the AI results folder) moved into project [projectId]'s media as
     * `<prefix>-<id>.png`, and the picture it now is; null when it is not a PNG or cannot be moved.
     */
    suspend fun adopt(projectId: String, file: File, prefix: String): MediaAsset? = withContext(io) {
        val (width, height) = pngSize(file) ?: return@withContext null
        val id = ids.newId()
        val target = locator.newProjectFile(projectId, prefix, PNG_EXTENSION, id)
        if (!moved(file, target)) return@withContext null
        MediaAsset(
            id = id,
            uri = OwnedMedia.projectUri(target.name),
            kind = MediaKind.IMAGE,
            displayName = target.name,
            mimeType = PNG_TYPE,
            width = width,
            height = height,
            rotationDegrees = 0,
            sizeBytes = target.length(),
            importedAtMillis = clock.nowMillis(),
        )
    }

    private fun moved(file: File, target: File): Boolean {
        if (file.renameTo(target)) return true
        return try {
            file.copyTo(target)
            file.delete()
            true
        } catch (e: IOException) {
            target.delete()
            false
        }
    }

    private companion object {
        const val PNG_EXTENSION = "png"
        const val PNG_TYPE = "image/png"
        val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val HEADER = "IHDR".toByteArray(Charsets.US_ASCII)

        /** The width and height in [file]'s PNG header, read without decoding it; null when it is not a PNG. */
        fun pngSize(file: File): Pair<Int, Int>? = try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val signature = ByteArray(SIGNATURE.size).also(input::readFully)
                input.readInt() // the header's length
                val name = ByteArray(HEADER.size).also(input::readFully)
                val width = input.readInt()
                val height = input.readInt()
                (width to height).takeIf { signature.contentEquals(SIGNATURE) && name.contentEquals(HEADER) && width > 0 && height > 0 }
            }
        } catch (e: IOException) {
            null
        }
    }
}
