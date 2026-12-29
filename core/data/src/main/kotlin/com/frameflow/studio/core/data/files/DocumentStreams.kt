package com.frameflow.studio.core.data.files

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Documents the user picked in the system file picker, by their URI. */
interface DocumentStreams {
    /** Opens [uri] for writing from the start, replacing what it held. Throws [IOException] if it cannot. */
    suspend fun openForWriting(uri: String): OutputStream

    /** Opens [uri] for reading. Throws [IOException] if it cannot. */
    suspend fun openForReading(uri: String): InputStream

    /** Deletes the document at [uri]. False if the provider refuses or anything goes wrong. */
    suspend fun delete(uri: String): Boolean
}

class ContentResolverDocumentStreams @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : DocumentStreams {

    override suspend fun openForWriting(uri: String): OutputStream = withContext(io) {
        open(uri) {
            val resolver = context.contentResolver
            // "wt" cuts off what a replaced file held past the new end; a few providers only take "w",
            // which is safe for the new, empty documents the save picker creates.
            try {
                resolver.openOutputStream(uri.toUri(), "wt")
            } catch (_: IllegalArgumentException) {
                resolver.openOutputStream(uri.toUri(), "w")
            } catch (_: UnsupportedOperationException) {
                resolver.openOutputStream(uri.toUri(), "w")
            }
        }
    }

    override suspend fun openForReading(uri: String): InputStream = withContext(io) {
        open(uri) { context.contentResolver.openInputStream(uri.toUri()) }
    }

    override suspend fun delete(uri: String): Boolean = withContext(io) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri.toUri())
        } catch (_: Exception) {
            // Refused, gone or not a document: the caller says the file may be left behind.
            false
        }
    }

    private inline fun <T : Any> open(uri: String, block: () -> T?): T = try {
        block() ?: throw FileNotFoundException(uri)
    } catch (e: SecurityException) {
        throw IOException("No access to $uri", e)
    } catch (e: IllegalArgumentException) {
        throw IOException("Cannot open $uri", e)
    }
}
