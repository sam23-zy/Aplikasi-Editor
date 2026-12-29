package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import com.frameflow.studio.core.common.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

/**
 * The frame readers the filmstrip shares: one [MediaMetadataRetriever] per clip, at most three
 * open, each released after ten seconds unused. Opening a video costs more than decoding one key
 * frame of it, and a filmstrip asks for many frames of the same few clips.
 */
@Singleton
class FrameReaders @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    private val pool = ReaderPool<String, MediaMetadataRetriever>(
        scope,
        open = ::openRetriever,
        // Not AutoCloseable before API 29.
        close = { it.release() },
    )

    /** Runs [read] with the open reader of the video at [uri]; reads of one video run one at a time. */
    suspend fun <T> use(uri: String, read: (MediaMetadataRetriever) -> T): T = pool.use(uri) { read(it) }

    private fun openRetriever(uri: String): MediaMetadataRetriever {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri.toUri())
        } catch (failure: Exception) {
            retriever.release()
            throw failure
        }
        return retriever
    }
}
