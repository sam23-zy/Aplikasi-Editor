package com.frameflow.studio.core.media.probe

import android.content.Context
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.ProjectDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Tells whether a project's media can still be opened (it may be deleted or its permission revoked). */
interface MediaAccess {
    suspend fun isReadable(uri: String): Boolean
}

/**
 * The ids of [document]'s media that cannot be opened now, looked for where [locator] finds it:
 * media the app owns lives in the app's own folders.
 */
suspend fun MediaAccess.offlineAssetIds(document: ProjectDocument, locator: MediaLocator): Set<String> =
    document.assets.filterNot { isReadable(locator.uriOf(it, document.id)) }.mapTo(mutableSetOf()) { it.id }

class AndroidMediaAccess @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MediaAccess {

    override suspend fun isReadable(uri: String): Boolean = withContext(io) {
        try {
            val parsed = uri.toUri()
            if (parsed.scheme == "file") return@withContext parsed.path?.let { File(it) }?.let { it.isFile && it.canRead() } == true
            context.contentResolver.openFileDescriptor(parsed, "r")?.use { true } ?: false
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }
}
