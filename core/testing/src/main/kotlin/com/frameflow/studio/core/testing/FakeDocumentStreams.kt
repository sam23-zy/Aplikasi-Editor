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

    override suspend fun openForWriting(uri: String): OutputStream {
        gate?.await()
        if (uri in unavailable) throw IOException("Cannot write $uri")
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

    fun text(uri: String): String? = files[uri]?.decodeToString()
}
