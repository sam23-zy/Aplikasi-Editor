package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.Prompt
import com.frameflow.studio.core.autoedit.ai.PromptPart
import java.io.File
import java.io.OutputStream
import java.util.Base64
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.Sink
import okio.buffer

/**
 * One generateContent request for Auto Edit, written to the sink as it goes so no file is held
 * whole in memory: the JSON around the media, and each picture or sound in base64 straight from its
 * file. [contentLength] is exact. One-shot (P12): OkHttp never sends it twice on its own.
 *
 * A [PromptPart.Media] whose file is not in [files] (or is gone) is left out, with the label just
 * before it. [onSent] hears (bytes sent, bytes in all) as the body goes out, on OkHttp's thread.
 */
internal class EditRequestBody(
    prompt: Prompt,
    files: Map<MediaKey, File>,
    temperature: Float,
    seed: Int,
    maxOutputTokens: Int,
    private val onSent: (sent: Long, total: Long) -> Unit,
) : RequestBody() {
    private sealed interface Piece {
        val length: Long

        class Text(val bytes: ByteArray) : Piece {
            override val length: Long get() = bytes.size.toLong()
        }

        /** [file] in base64: four characters for every three bytes, the last group padded. */
        class Base64Of(val file: File, size: Long) : Piece {
            override val length: Long = (size + 2) / 3 * 4
        }
    }

    private val pieces: List<Piece>
    private val length: Long

    init {
        val out = mutableListOf<Piece>()
        val text = StringBuilder()
        fun flush() {
            if (text.isNotEmpty()) out += Piece.Text(text.toString().encodeToByteArray())
            text.setLength(0)
        }
        val system = buildJsonObject { putJsonArray("parts") { add(buildJsonObject { put("text", prompt.system) }) } }
        text.append("{\"systemInstruction\":").append(system).append(",\"contents\":[{\"role\":\"user\",\"parts\":[")
        sendable(prompt.parts, files).forEachIndexed { index, part ->
            if (index > 0) text.append(',')
            when (part) {
                is PromptPart.Text -> text.append(buildJsonObject { put("text", part.text) })
                is PromptPart.Media -> {
                    val file = files.getValue(part.key)
                    text.append("{\"inlineData\":{\"mimeType\":").append(JsonPrimitive(mediaType(part.key))).append(",\"data\":\"")
                    flush()
                    out += Piece.Base64Of(file, file.length())
                    text.append("\"}}")
                }
            }
        }
        val config = buildJsonObject {
            put("temperature", temperature)
            put("seed", seed)
            put("maxOutputTokens", maxOutputTokens)
            put("responseMimeType", "application/json")
            put("responseJsonSchema", prompt.schema)
        }
        text.append("]}],\"generationConfig\":").append(config).append('}')
        flush()
        pieces = out
        length = out.sumOf { it.length }
    }

    override fun contentType(): MediaType = JSON

    override fun contentLength(): Long = length

    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        val counted = Counted(sink).buffer()
        for (piece in pieces) {
            when (piece) {
                is Piece.Text -> counted.write(piece.bytes)
                is Piece.Base64Of -> Base64.getEncoder().wrap(Unclosed(counted)).use { encoder ->
                    piece.file.inputStream().use { input -> input.copyTo(encoder, READ_BYTES) }
                }
            }
        }
        counted.flush()
    }

    /** Counts what reaches [sink], and tells [onSent]. */
    private inner class Counted(sink: Sink) : ForwardingSink(sink) {
        private var sent = 0L

        override fun write(source: Buffer, byteCount: Long) {
            super.write(source, byteCount)
            sent += byteCount
            onSent(sent, length)
        }
    }

    /** Writes into [sink] and leaves it open when closed: the body goes on after each file. */
    private class Unclosed(private val sink: BufferedSink) : OutputStream() {
        override fun write(b: Int) {
            sink.writeByte(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            sink.write(b, off, len)
        }

        override fun close() = Unit
    }

    internal companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val READ_BYTES = 48 * 1024

        fun mediaType(key: MediaKey): String = if (key.sound) "audio/aac" else "image/jpeg"

        /** [parts] without the media that has no file, and without each such medium's label. */
        fun sendable(parts: List<PromptPart>, files: Map<MediaKey, File>): List<PromptPart> {
            val kept = mutableListOf<PromptPart>()
            for (part in parts) {
                if (part is PromptPart.Media && files[part.key]?.isFile != true) {
                    if (kept.lastOrNull() == PromptPart.Text(EditPrompt.label(part.key))) kept.removeAt(kept.lastIndex)
                    continue
                }
                kept += part
            }
            return kept
        }
    }
}
