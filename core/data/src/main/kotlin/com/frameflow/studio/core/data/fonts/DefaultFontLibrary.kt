package com.frameflow.studio.core.data.fonts

import android.graphics.Typeface
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.files.DocumentStreams
import com.frameflow.studio.core.data.project.AtomicFileWriter
import com.frameflow.studio.core.media.text.BuiltinFonts
import com.frameflow.studio.core.media.text.SystemFonts
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The folder of imported fonts, `filesDir/fonts`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class FontsDir

/** What `library.json` holds: each font with the name of its file beside it. */
@Serializable
internal data class FontIndex(val fonts: List<StoredFont> = emptyList())

@Serializable
internal data class StoredFont(val id: String, val name: String, val addedAtMillis: Long, val file: String) {
    fun public() = UserFont(id, name, addedAtMillis)
}

/**
 * The font library kept in [root]: each font as `<id>.<ttf|otf|ttc>`, listed in `library.json`.
 * The phone's typefaces and the app's own display fonts ([builtins]) are answered too.
 * The index is read on [io] when the library is made, and the list is empty until it has been;
 * every change rewrites it whole, through a temporary file. Typefaces are loaded when first asked
 * for, or ahead by [warm], and kept.
 */
@Singleton
class DefaultFontLibrary @Inject constructor(
    @param:FontsDir private val root: File,
    private val streams: DocumentStreams,
    private val clock: Clock,
    private val ids: IdGenerator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope scope: CoroutineScope,
    private val builtins: BuiltinFonts,
) : FontLibrary {
    private val indexFile = File(root, INDEX)
    private val mutex = Mutex()

    @Volatile
    private var index = FontIndex()
    private val typefaces = ConcurrentHashMap<String, Typeface>()
    private val _fonts = MutableStateFlow(emptyList<UserFont>())
    override val fonts: StateFlow<List<UserFont>> = _fonts.asStateFlow()

    private val loaded: Job = scope.launch(io) {
        mutex.withLock {
            // Copies cut short by the app closing mid-import.
            root.listFiles { file -> file.name.endsWith(PART) }?.forEach { it.delete() }
            show(readIndex())
        }
    }

    override fun typeface(fontId: String): Typeface? {
        if (fontId.startsWith(BUILTIN_PREFIX)) return builtins.typeface(fontId)
        if (!fontId.startsWith(FONT_PREFIX)) return SystemFonts.typeface(fontId)
        val id = fontId.removePrefix(FONT_PREFIX)
        typefaces[id]?.let { return it }
        val stored = index.fonts.firstOrNull { it.id == id } ?: return null
        val typeface = readable(File(root, stored.file)) ?: return null
        val kept = typefaces.putIfAbsent(id, typeface) ?: typeface
        // Deleted while it was being read.
        if (index.fonts.none { it.id == id }) {
            typefaces.remove(id)
            return null
        }
        return kept
    }

    override suspend fun warm(fontIds: Collection<String>) = withContext(io) {
        loaded.join()
        for (fontId in fontIds) typeface(fontId)
    }

    override suspend fun import(uri: String, displayName: String?): FontImport = withContext(io) {
        loaded.join()
        if (index.fonts.size >= FontLibrary.MAX_FONTS) return@withContext FontImport.Full
        val id = ids.newId()
        val part = File(root, "$id$PART")
        try {
            val bytes = try {
                root.mkdirs()
                streams.openForReading(uri).use { input -> part.outputStream().use { output -> input.copyAtMost(output, FontLibrary.MAX_BYTES + 1L) } }
            } catch (_: IOException) {
                return@withContext FontImport.Unreadable
            } catch (_: SecurityException) {
                return@withContext FontImport.Unreadable
            }
            if (bytes > FontLibrary.MAX_BYTES) return@withContext FontImport.TooLarge
            val extension = extensionOf(part) ?: return@withContext FontImport.NotAFont
            val typeface = readable(part) ?: return@withContext FontImport.NotAFont
            val file = File(root, "$id.$extension")
            if (!part.renameTo(file)) return@withContext FontImport.Unreadable
            mutex.withLock {
                if (index.fonts.size >= FontLibrary.MAX_FONTS) {
                    file.delete()
                    return@withLock FontImport.Full
                }
                val stored = StoredFont(id, nameOf(displayName), clock.nowMillis(), file.name)
                try {
                    commit(index.copy(fonts = listOf(stored) + index.fonts))
                } catch (_: IOException) {
                    file.delete()
                    return@withLock FontImport.Unreadable
                }
                typefaces[id] = typeface
                FontImport.Imported(stored.public())
            }
        } finally {
            part.delete()
        }
    }

    override suspend fun delete(id: String) {
        withContext(io) {
            loaded.join()
            mutex.withLock {
                val stored = index.fonts.firstOrNull { it.id == id } ?: return@withLock
                try {
                    commit(index.copy(fonts = index.fonts - stored))
                } catch (_: IOException) {
                    // The index still lists it, so its file stays.
                    return@withLock
                }
                typefaces.remove(id)
                File(root, stored.file).delete()
            }
        }
    }

    /** Writes [next] to disk first, so the list never shows what was not stored. */
    private fun commit(next: FontIndex) {
        AtomicFileWriter.write(indexFile, json.encodeToString(FontIndex.serializer(), next).toByteArray(Charsets.UTF_8))
        show(next)
    }

    private fun show(next: FontIndex) {
        index = next
        _fonts.value = next.fonts.map { it.public() }
    }

    private fun readIndex(): FontIndex = try {
        if (!indexFile.isFile) {
            FontIndex()
        } else {
            val read = json.decodeFromString(FontIndex.serializer(), indexFile.readText(Charsets.UTF_8))
            read.copy(fonts = read.fonts.filter { ID.matches(it.id) && FILE.matches(it.file) && it.file.startsWith("${it.id}.") })
        }
    } catch (_: Exception) {
        FontIndex()
    }

    /** The extension [file]'s first bytes call for, or null when they are not a font's. */
    private fun extensionOf(file: File): String? {
        val magic = ByteArray(4)
        val read = file.inputStream().use { input ->
            var total = 0
            while (total < magic.size) {
                val count = input.read(magic, total, magic.size - total)
                if (count < 0) break
                total += count
            }
            total
        }
        if (read < magic.size) return null
        return when {
            magic.contentEquals(byteArrayOf(0, 1, 0, 0)) || magic.contentEquals("true".toByteArray()) -> "ttf"
            magic.contentEquals("OTTO".toByteArray()) -> "otf"
            magic.contentEquals("ttcf".toByteArray()) -> "ttc"
            else -> null
        }
    }

    /** [file] as a typeface, or null when this phone cannot read it. */
    private fun readable(file: File): Typeface? = try {
        Typeface.Builder(file).build()
    } catch (_: RuntimeException) {
        null
    }

    private fun nameOf(displayName: String?): String {
        val name = displayName?.trim().orEmpty()
        val bare = name.substringBeforeLast('.').takeIf { name.contains('.') && it.isNotBlank() } ?: name
        return bare.trim().take(FontLibrary.MAX_NAME).trim().ifEmpty { DEFAULT_NAME }
    }

    private companion object {
        const val INDEX = "library.json"
        const val PART = ".part"
        const val FONT_PREFIX = "font:"
        const val BUILTIN_PREFIX = "builtin:"
        const val DEFAULT_NAME = "Font"
        val ID = Regex("[A-Za-z0-9_-]{1,64}")
        val FILE = Regex("[A-Za-z0-9_-]{1,64}\\.(ttf|otf|ttc)")
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}

/** Copies at most [limit] bytes to [output] and says how many it copied. */
private fun InputStream.copyAtMost(output: OutputStream, limit: Long): Long {
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var total = 0L
    while (total < limit) {
        val count = read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
        if (count < 0) break
        output.write(buffer, 0, count)
        total += count
    }
    return total
}

private const val COPY_BUFFER_BYTES = 64 * 1024
