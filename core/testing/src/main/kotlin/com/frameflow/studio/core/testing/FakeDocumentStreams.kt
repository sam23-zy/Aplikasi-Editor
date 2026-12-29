package com.frameflow.studio.core.testing

import com.frameflow.studio.core.data.files.DocumentStreams
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred

/** Picked documents kept in memory: [files] holds each document's bytes once it is closed. */
class FakeDocumentStreams : DocumentStreams {
    val files = mutableMapOf<String, ByteArray>()

    /** Documents that refuse to open, as a revoked or offline provider would. */
    val unavailable = mutableSetOf<String>()

    /** While set, opening any document waits for it, as a slow provider would. */
    var gate: CompletableDeferred<Unit>? = null

    /** Documents that open but fail part-way through a write, as a provider whose disk fills up. */
    val brokenWrites = mutableSetOf<String>()

    private val deletedUris = mutableListOf<String>()

    /** The documents deleted, in order. */
    val deleted: List<String> get() = deletedUris.toList()

    /** Refuses every delete, as a provider that does not let apps delete would. */
    var refuseDelete = false

    override suspend fun openForWriting(uri: String): OutputStream {
        gate?.await()
        if (uri in unavailable) throw IOException("Cannot write $uri")
        if (uri in brokenWrites) {
            files[uri] = ByteArray(0)
            return object : OutputStream() {
                override fun write(b: Int) = throw IOException("No space left for $uri")
            }
        }
        return object : ByteArrayOutputStream() {
            override fun close() {
                super.close()
                files[uri] = toByteArray()
            }
        }
    }

    override suspend fun openForReading(uri: String): InputStream {
        gate?.await()
        if (uri in unavailable) throw IOException("Cannot read $uri")
        return ByteArrayInputStream(files[uri] ?: throw FileNotFoundException(uri))
    }

    override suspend fun delete(uri: String): Boolean {
        if (refuseDelete) return false
        files.remove(uri)
        deletedUris += uri
        return true
    }

    fun text(uri: String): String? = files[uri]?.decodeToString()
}
