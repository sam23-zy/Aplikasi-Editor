package com.frameflow.studio.feature.editor.captions

import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.files.DocumentStreams
import com.frameflow.studio.core.model.Srt
import com.frameflow.studio.core.model.SrtTooLargeException
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Subtitle files picked in the system's file dialogs, read and written through their providers. */
class CaptionFiles @Inject constructor(
    private val streams: DocumentStreams,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /**
     * The bytes of [uri]. A file over [Srt.MAX_BYTES] is not read past that.
     *
     * @throws SrtTooLargeException for a file over [Srt.MAX_BYTES].
     * @throws IOException when it cannot be read.
     */
    suspend fun read(uri: String): ByteArray = withContext(io) {
        streams.openForReading(uri).use { input ->
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                bytes.write(buffer, 0, count)
                if (bytes.size() > Srt.MAX_BYTES) throw SrtTooLargeException()
            }
            bytes.toByteArray()
        }
    }

    /**
     * Writes [srt] to [uri] as UTF-8, in place of what it held.
     *
     * @throws IOException when it cannot be written.
     */
    suspend fun write(uri: String, srt: String) {
        withContext(io) {
            streams.openForWriting(uri).use { it.write(srt.toByteArray(Charsets.UTF_8)) }
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}
