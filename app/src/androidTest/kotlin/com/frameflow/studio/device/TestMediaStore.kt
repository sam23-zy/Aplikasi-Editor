package com.frameflow.studio.device

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Puts the test media into MediaStore the way a camera or a download would, so the gallery finds
 * it like any other. Each file is found by its name and folder first, so seeding twice adds nothing.
 */
internal object TestMediaStore {
    private const val FOLDER = "FRAMEFLOW test"
    private const val SCAN_TIMEOUT_S = 30L

    fun seed(target: Context, test: Context): SeededMedia = SeededMedia(
        clipA = put(target, test, "clip-a.mp4", "video/mp4", video = true),
        clipB = put(target, test, "clip-b.mp4", "video/mp4", video = true),
        photo = put(target, test, "photo.jpg", "image/jpeg", video = false),
    )

    private fun put(target: Context, test: Context, name: String, mime: String, video: Boolean): Uri =
        if (Build.VERSION.SDK_INT >= 29) insert(target, test, name, mime, video) else scan(target, test, name, mime, video)

    private fun insert(target: Context, test: Context, name: String, mime: String, video: Boolean): Uri {
        val collection = if (video) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val folder = (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/$FOLDER/"
        val resolver = target.contentResolver
        resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(name, folder),
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) return ContentUris.withAppendedId(collection, cursor.getLong(0)) }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(collection, values)) { "MediaStore refused $name" }
        checkNotNull(resolver.openOutputStream(uri)) { "No stream for $uri" }.use { out ->
            test.assets.open(name).use { it.copyTo(out) }
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    /** Android 8 and 9: the file goes into the public folder, and the media scanner adds it. */
    @Suppress("DEPRECATION")
    private fun scan(target: Context, test: Context, name: String, mime: String, video: Boolean): Uri {
        val folder = File(
            Environment.getExternalStoragePublicDirectory(if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES),
            FOLDER,
        ).apply { mkdirs() }
        val file = File(folder, name)
        if (!file.isFile) test.assets.open(name).use { input -> file.outputStream().use(input::copyTo) }
        val scanned = AtomicReference<Uri?>(null)
        val done = CountDownLatch(1)
        MediaScannerConnection.scanFile(target, arrayOf(file.path), arrayOf(mime)) { _, uri ->
            scanned.set(uri)
            done.countDown()
        }
        check(done.await(SCAN_TIMEOUT_S, TimeUnit.SECONDS)) { "The media scanner did not add $name in $SCAN_TIMEOUT_S s" }
        return checkNotNull(scanned.get()) { "The media scanner did not add $name" }
    }
}
