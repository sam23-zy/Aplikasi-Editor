package com.frameflow.studio.core.media.probe

import android.content.Context
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Tells whether a project's media can still be opened (it may be deleted or its permission revoked). */
interface MediaAccess {
    suspend fun isReadable(uri: String): Boolean
}

class AndroidMediaAccess @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MediaAccess {

    override suspend fun isReadable(uri: String): Boolean = withContext(io) {
        try {
            context.contentResolver.openFileDescriptor(uri.toUri(), "r")?.use { true } ?: false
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
