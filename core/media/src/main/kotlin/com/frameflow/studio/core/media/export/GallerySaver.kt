package com.frameflow.studio.core.media.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Which gallery folder a saved file goes into. */
enum class SavedKind {
    VIDEO,
    PHOTO,
    AUDIO,
    ;

    /**
     * The shared folder: Movies, Pictures or Music. Read when a file is saved, not when the kinds
     * are made, so code that only names a kind runs without Android.
     */
    internal val directory: String
        get() = when (this) {
            VIDEO -> Environment.DIRECTORY_MOVIES
            PHOTO -> Environment.DIRECTORY_PICTURES
            AUDIO -> Environment.DIRECTORY_MUSIC
        }
}

/**
 * Puts finished files into the device's gallery, as copies in a FRAMEFLOW folder of Movies,
 * Pictures or Music. The file in app storage stays the caller's to delete.
 */
class GallerySaver @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** How long Android 8 and 9 are given to scan a copy before it is added to the gallery by its path. */
    internal var scanTimeoutMillis = SCAN_TIMEOUT_MS

    /**
     * Copies [file] into the gallery as [displayName] and returns the item's content uri. Throws
     * [ExportFailure]; whatever was written is deleted first.
     */
    suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): Uri = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStore(file, displayName, mimeType, kind)
            } else {
                saveToFolder(file, displayName, mimeType, kind)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ExportFailure.from(e)
        }
    }

    /** The folder as the gallery shows it: Movies/FRAMEFLOW, Pictures/FRAMEFLOW or Music/FRAMEFLOW. */
    fun folderName(kind: SavedKind): String = "${kind.directory}/$FOLDER"

    /** The MediaStore collection that [kind] is saved into. */
    internal fun collectionOf(kind: SavedKind): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
            when (kind) {
                SavedKind.VIDEO -> MediaStore.Video.Media.getContentUri(volume)
                SavedKind.PHOTO -> MediaStore.Images.Media.getContentUri(volume)
                SavedKind.AUDIO -> MediaStore.Audio.Media.getContentUri(volume)
            }
        } else {
            when (kind) {
                SavedKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                SavedKind.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                SavedKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
        }

    /** Android 10 and higher: a MediaStore item in the folder, hidden from other apps until it is whole. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun saveToMediaStore(file: File, displayName: String, mimeType: String, kind: SavedKind): Uri {
        val resolver = context.contentResolver
        val collection = collectionOf(kind)
        file.inputStream().use { input ->
            val pending = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folderName(kind))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, pending) ?: throw IOException("The gallery did not take $displayName")
            try {
                val output = resolver.openOutputStream(uri, "w") ?: throw IOException("The gallery gave nowhere to write $displayName")
                output.use { copy(input, it) }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                return uri
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        }
    }

    /** Android 8 and 9: a copy in the public folder under a name no file there has, then scanned. */
    private suspend fun saveToFolder(file: File, displayName: String, mimeType: String, kind: SavedKind): Uri {
        @Suppress("DEPRECATION")
        val folder = File(Environment.getExternalStoragePublicDirectory(kind.directory), FOLDER)
        file.inputStream().use { input ->
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot make $folder")
            val target = freeFile(folder, displayName)
            try {
                target.outputStream().use { copy(input, it) }
                return scanned(target, mimeType) ?: inserted(target, mimeType, kind)
            } catch (e: Throwable) {
                target.delete()
                throw e
            }
        }
    }

    /** "Trip.mp4", or else "Trip (1).mp4" and on, claimed so that no other save takes it. */
    private fun freeFile(folder: File, displayName: String): File {
        val dot = displayName.lastIndexOf('.').takeIf { it > 0 } ?: displayName.length
        val base = displayName.substring(0, dot)
        val extension = displayName.substring(dot)
        for (number in 0..MAX_NUMBER) {
            val candidate = File(folder, if (number == 0) displayName else "$base ($number)$extension")
            if (candidate.createNewFile()) return candidate
        }
        throw IOException("No free name for $displayName in $folder")
    }

    /** The gallery's uri for [target] once the media scanner has added it; null if it does not answer in time. */
    private suspend fun scanned(target: File, mimeType: String): Uri? = withTimeoutOrNull(scanTimeoutMillis) {
        suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf(mimeType)) { _, uri -> continuation.resume(uri) }
        }
    }

    /** Adds [target] to the gallery by its path, as Android 9 and lower allow. */
    @Suppress("DEPRECATION")
    private fun inserted(target: File, mimeType: String, kind: SavedKind): Uri {
        val collection = collectionOf(kind)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DATA, target.path)
            put(MediaStore.MediaColumns.DISPLAY_NAME, target.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        }
        return context.contentResolver.insert(collection, values) ?: throw IOException("The gallery did not take ${target.name}")
    }

    /** Copies in pieces, stopping when the save is cancelled. */
    private suspend fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
    }

    private companion object {
        const val FOLDER = "FRAMEFLOW"
        const val SCAN_TIMEOUT_MS = 10_000L
        const val COPY_BUFFER_BYTES = 256 * 1024
        const val MAX_NUMBER = 999
    }
}
