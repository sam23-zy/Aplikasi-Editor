package com.frameflow.studio.core.media.store

import android.content.Context
import android.database.ContentObserver
import android.provider.MediaStore
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** A photo or video in the device's media library, as MediaStore describes it. */
data class DeviceMedia(
    val id: Long,
    val uri: String,
    val kind: MediaKind,
    val displayName: String,
    val mimeType: String?,
    /** 0 for photos. */
    val durationMs: Long,
    val width: Int,
    val height: Int,
    /** Clockwise rotation in degrees; MediaStore only knows it for videos from Android 10. */
    val orientation: Int,
    val sizeBytes: Long,
    /** When it was taken, or else when it was last modified. */
    val dateTakenMillis: Long,
    val bucketId: String?,
    /** Null when MediaStore has no name: the UI labels it in the user's language. */
    val bucketName: String?,
)

/**
 * A folder of media. [id] is null for the "All media" album; [name] is null for that album and
 * for folders without a name, which the UI labels in the user's language.
 */
data class DeviceAlbum(
    val id: String?,
    val name: String?,
    val coverUri: String,
    val coverKind: MediaKind,
    val count: Int,
)

/** Reads the device's photos and videos. Everything runs off the main thread. */
interface MediaStoreSource {
    /** Media of [kinds], newest first, optionally limited to one album. */
    suspend fun query(kinds: Set<MediaKind>, bucketId: String? = null): List<DeviceMedia>

    /** "All media" followed by the device's albums that hold media of [kinds]; empty when there is none. */
    suspend fun albums(kinds: Set<MediaKind>): List<DeviceAlbum>

    /** Emits whenever the device's photos or videos change. */
    fun changes(): Flow<Unit>
}

class AndroidMediaStoreSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MediaStoreSource {

    override suspend fun query(kinds: Set<MediaKind>, bucketId: String?): List<DeviceMedia> = withContext(io) {
        val mediaTypes = kinds.mapNotNull(::mediaTypeOf)
        if (mediaTypes.isEmpty()) return@withContext emptyList()
        val selection = buildString {
            append("${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${mediaTypes.joinToString(",")})")
            append(" AND ${MediaStore.MediaColumns.SIZE} > 0")
            if (bucketId != null) append(" AND ${MediaStore.Images.ImageColumns.BUCKET_ID} = ?")
        }
        val arguments = bucketId?.let { arrayOf(it) }
        try {
            context.contentResolver
                .query(FILES_URI, CursorMapping.PROJECTION, selection, arguments, null)
                ?.use(CursorMapping::readAll)
                .orEmpty()
                .newestFirst()
        } catch (_: SecurityException) {
            // No media permission (or it was revoked while the query ran): there is nothing we may show.
            emptyList()
        }
    }

    override suspend fun albums(kinds: Set<MediaKind>): List<DeviceAlbum> = AlbumGrouping.group(query(kinds))

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    private fun mediaTypeOf(kind: MediaKind): Int? = when (kind) {
        MediaKind.IMAGE -> MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        MediaKind.VIDEO -> MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        MediaKind.AUDIO -> null
    }

    private companion object {
        val FILES_URI = MediaStore.Files.getContentUri("external")
    }
}
