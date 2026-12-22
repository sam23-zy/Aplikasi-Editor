package com.frameflow.studio

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore

/**
 * The device's media library with one video in it, "Holiday.mp4", for the gallery under
 * Robolectric. Its file cannot be opened, so nothing can decode it.
 */
class OneVideoMediaStore : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val columns = projection ?: ROW.keys.toTypedArray()
        return MatrixCursor(columns).apply { addRow(columns.map { ROW[it] }) }
    }

    override fun getType(uri: Uri): String = "video/mp4"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        val ROW: Map<String, Any?> = mapOf(
            MediaStore.Files.FileColumns._ID to 1L,
            MediaStore.Files.FileColumns.MEDIA_TYPE to MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO,
            MediaStore.MediaColumns.DISPLAY_NAME to "Holiday.mp4",
            MediaStore.MediaColumns.MIME_TYPE to "video/mp4",
            MediaStore.Video.VideoColumns.DURATION to 5_000L,
            MediaStore.MediaColumns.WIDTH to 1280,
            MediaStore.MediaColumns.HEIGHT to 720,
            MediaStore.MediaColumns.SIZE to 1_000_000L,
            MediaStore.MediaColumns.DATE_MODIFIED to 1_700_000_000L,
            MediaStore.Images.ImageColumns.BUCKET_ID to "1",
            MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME to "Camera",
        )
    }
}
