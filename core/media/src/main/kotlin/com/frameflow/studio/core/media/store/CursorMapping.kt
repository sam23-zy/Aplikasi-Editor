package com.frameflow.studio.core.media.store

import android.content.ContentUris
import android.database.Cursor
import android.provider.MediaStore
import com.frameflow.studio.core.model.MediaKind

/** Turns rows of MediaStore's files table into [DeviceMedia]. */
internal object CursorMapping {

    // Column names that exist on every supported Android version (their API 29 MediaColumns
    // twins have the same names).
    val PROJECTION: Array<String> = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.Video.VideoColumns.DURATION,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.Images.ImageColumns.ORIENTATION,
        MediaStore.MediaColumns.SIZE,
        MediaStore.Images.ImageColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.Images.ImageColumns.BUCKET_ID,
        MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
    )

    /** Every photo and video row of [cursor], in cursor order; other rows are skipped. */
    fun readAll(cursor: Cursor): List<DeviceMedia> {
        val columns = Columns(cursor)
        val result = ArrayList<DeviceMedia>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            read(cursor, columns)?.let(result::add)
        }
        return result
    }

    private fun read(cursor: Cursor, columns: Columns): DeviceMedia? {
        val id = cursor.longOrNull(columns.id) ?: return null
        val mimeType = cursor.stringOrNull(columns.mimeType)
        val kind = kindOf(cursor.intOrNull(columns.mediaType), mimeType) ?: return null
        val base = when (kind) {
            MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        return DeviceMedia(
            id = id,
            uri = ContentUris.withAppendedId(base, id).toString(),
            kind = kind,
            displayName = cursor.stringOrNull(columns.displayName).orEmpty(),
            mimeType = mimeType,
            durationMs = if (kind == MediaKind.VIDEO) cursor.longOrNull(columns.duration) ?: 0 else 0,
            width = cursor.intOrNull(columns.width) ?: 0,
            height = cursor.intOrNull(columns.height) ?: 0,
            orientation = cursor.intOrNull(columns.orientation) ?: 0,
            sizeBytes = cursor.longOrNull(columns.size) ?: 0,
            dateTakenMillis = cursor.longOrNull(columns.dateTaken)
                ?: cursor.longOrNull(columns.dateModified)?.times(1_000)
                ?: 0,
            bucketId = cursor.stringOrNull(columns.bucketId),
            bucketName = cursor.stringOrNull(columns.bucketName),
        )
    }

    private fun kindOf(mediaType: Int?, mimeType: String?): MediaKind? = when (mediaType) {
        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaKind.IMAGE
        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaKind.VIDEO
        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE, null -> visualKindOfMime(mimeType)
        else -> null
    }

    private class Columns(cursor: Cursor) {
        val id = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
        val mediaType = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val displayName = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
        val mimeType = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
        val duration = cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
        val width = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
        val height = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
        val orientation = cursor.getColumnIndex(MediaStore.Images.ImageColumns.ORIENTATION)
        val size = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
        val dateTaken = cursor.getColumnIndex(MediaStore.Images.ImageColumns.DATE_TAKEN)
        val dateModified = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
        val bucketId = cursor.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_ID)
        val bucketName = cursor.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
    }

    private fun Cursor.longOrNull(index: Int): Long? = if (index < 0 || isNull(index)) null else getLong(index)

    private fun Cursor.intOrNull(index: Int): Int? = if (index < 0 || isNull(index)) null else getInt(index)

    private fun Cursor.stringOrNull(index: Int): String? = if (index < 0 || isNull(index)) null else getString(index)
}

/** [MediaKind.IMAGE] for `image/…`, [MediaKind.VIDEO] for `video/…`, otherwise null. */
internal fun visualKindOfMime(mimeType: String?): MediaKind? = when {
    mimeType == null -> null
    mimeType.startsWith("image/") -> MediaKind.IMAGE
    mimeType.startsWith("video/") -> MediaKind.VIDEO
    else -> null
}

/** Newest first; items taken at the same moment keep MediaStore's newest-added-first order. */
internal fun List<DeviceMedia>.newestFirst(): List<DeviceMedia> =
    sortedWith(compareByDescending<DeviceMedia> { it.dateTakenMillis }.thenByDescending { it.id })
