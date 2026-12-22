package com.frameflow.studio.core.media.store

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.provider.MediaStore
import com.frameflow.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** A song or other sound in the device's media library, as MediaStore describes it. */
data class DeviceAudio(
    val uri: String,
    val title: String,
    /** Null when MediaStore does not know it. */
    val artist: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
)

/** Reads the device's music and other sounds. Everything runs off the main thread. */
interface AudioStoreSource {
    /** Every sound with a length, newest first; empty without the permission to read them. */
    suspend fun query(): List<DeviceAudio>

    /** Emits whenever the device's sounds change. */
    fun changes(): Flow<Unit>
}

class AndroidAudioStoreSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : AudioStoreSource {

    override suspend fun query(): List<DeviceAudio> = withContext(io) {
        try {
            context.contentResolver
                .query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    AudioCursorMapping.PROJECTION,
                    "${MediaStore.Audio.Media.DURATION} > 0",
                    null,
                    "${MediaStore.Audio.Media.DATE_ADDED} DESC, ${MediaStore.Audio.Media._ID} DESC",
                )
                ?.use(AudioCursorMapping::readAll)
                .orEmpty()
        } catch (_: SecurityException) {
            // No permission (or it was revoked while the query ran): there is nothing we may show.
            emptyList()
        }
    }

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()
}

/** Turns rows of MediaStore's audio table into [DeviceAudio]. */
internal object AudioCursorMapping {
    val PROJECTION: Array<String> = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.SIZE,
        MediaStore.Audio.Media.MIME_TYPE,
    )

    /** Every row of [cursor] with a length, in cursor order. */
    fun readAll(cursor: Cursor): List<DeviceAudio> {
        val id = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
        val title = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        val name = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
        val duration = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
        val size = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
        val mimeType = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        val result = ArrayList<DeviceAudio>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            val rowId = cursor.longOrNull(id) ?: continue
            val durationMs = cursor.longOrNull(duration)?.takeIf { it > 0 } ?: continue
            result += DeviceAudio(
                uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, rowId).toString(),
                title = cursor.stringOrNull(title)?.takeIf { it.isNotBlank() }
                    ?: cursor.stringOrNull(name)?.substringBeforeLast('.').orEmpty(),
                artist = cursor.stringOrNull(artist)?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING },
                durationMs = durationMs,
                sizeBytes = cursor.longOrNull(size) ?: 0,
                mimeType = cursor.stringOrNull(mimeType),
            )
        }
        return result
    }

    private fun Cursor.longOrNull(index: Int): Long? = if (index < 0 || isNull(index)) null else getLong(index)

    private fun Cursor.stringOrNull(index: Int): String? = if (index < 0 || isNull(index)) null else getString(index)
}
