package com.frameflow.studio.core.data.looks

import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.files.DocumentStreams
import com.frameflow.studio.core.data.project.AtomicFileWriter
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.CubeLutParser
import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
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

/** What `library.json` holds; the tables themselves are `luts/<id>.cube` beside it. */
@Serializable
internal data class LookIndex(val luts: List<SavedLut> = emptyList(), val presets: List<ColorPreset> = emptyList())

/** The folder of the looks library, `filesDir/looks`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LooksDir

/**
 * The looks library kept in [root]. The index is read on [io] when the library is made, and the
 * lists are empty until it has been; every change rewrites it whole, through a temporary file, so
 * a crash leaves the old or the new list, never half of one.
 */
@Singleton
class DefaultLookLibrary @Inject constructor(
    @param:LooksDir private val root: File,
    private val streams: DocumentStreams,
    private val clock: Clock,
    private val ids: IdGenerator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope scope: CoroutineScope,
) : LookLibrary {
    private val lutDir = File(root, "luts")
    private val indexFile = File(root, INDEX)
    private val mutex = Mutex()
    private var index = LookIndex()
    private val parsed = object : LinkedHashMap<String, Lut3d>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lut3d>?) = size > CACHED_LUTS
    }

    private val _luts = MutableStateFlow(emptyList<SavedLut>())
    private val _presets = MutableStateFlow(emptyList<ColorPreset>())
    override val luts: StateFlow<List<SavedLut>> = _luts.asStateFlow()
    override val presets: StateFlow<List<ColorPreset>> = _presets.asStateFlow()

    private val loaded: Job = scope.launch(io) {
        mutex.withLock { show(readIndex()) }
    }

    override fun lut(choice: FilterChoice): Lut3d? = when {
        choice.id.startsWith(FilterChoice.BUILTIN_PREFIX) -> BuiltInLooks.lut(choice.id.removePrefix(FilterChoice.BUILTIN_PREFIX))
        choice.id.startsWith(FilterChoice.LUT_PREFIX) -> importedLut(choice.id.removePrefix(FilterChoice.LUT_PREFIX))
        else -> null
    }

    override suspend fun importLut(uri: String, fallbackName: String): LutImport = withContext(io) {
        val text = try {
            streams.openForReading(uri).use { input ->
                val bytes = input.readAtMost(CubeLutParser.MAX_BYTES + 1)
                if (bytes.size > CubeLutParser.MAX_BYTES) return@withContext LutImport.Refused(InvalidLutException.Reason.TOO_LARGE)
                bytes.decodeToString()
            }
        } catch (_: IOException) {
            return@withContext LutImport.Unreadable
        }
        val cube = try {
            CubeLutParser.parse(text)
        } catch (e: InvalidLutException) {
            return@withContext LutImport.Refused(e.reason)
        }
        loaded.join()
        mutex.withLock {
            if (index.luts.size >= LookLibrary.MAX_LUTS) return@withLock LutImport.Full
            val saved = SavedLut(
                id = ids.newId(),
                name = cleanName(cube.title) ?: cleanName(fallbackName.substringBeforeLast('.')) ?: DEFAULT_NAME,
                addedAtMillis = clock.nowMillis(),
            )
            val file = lutFile(saved.id)
            try {
                AtomicFileWriter.write(file, text.toByteArray(Charsets.UTF_8))
                commit(index.copy(luts = listOf(saved) + index.luts))
            } catch (_: IOException) {
                file.delete()
                return@withLock LutImport.Unreadable
            }
            synchronized(parsed) { parsed[saved.id] = cube.lut.resampled() }
            LutImport.Imported(saved)
        }
    }

    override suspend fun renameLut(id: String, name: String) = change { current ->
        val clean = cleanName(name) ?: return@change current
        current.copy(luts = current.luts.map { if (it.id == id) it.copy(name = clean) else it })
    }

    override suspend fun deleteLut(id: String) {
        change { current -> current.copy(luts = current.luts.filterNot { it.id == id }) }
        withContext(io) {
            synchronized(parsed) { parsed.remove(id) }
            lutFile(id).delete()
        }
    }

    override suspend fun savePreset(name: String, grade: ColorGrade): ColorPreset? {
        if (!grade.isValid) return null
        var saved: ColorPreset? = null
        change { current ->
            if (current.presets.size >= LookLibrary.MAX_PRESETS) return@change current
            val preset = ColorPreset(ids.newId(), cleanName(name) ?: DEFAULT_NAME, grade, clock.nowMillis())
            saved = preset
            current.copy(presets = listOf(preset) + current.presets)
        }
        return saved
    }

    override suspend fun renamePreset(id: String, name: String) = change { current ->
        val clean = cleanName(name) ?: return@change current
        current.copy(presets = current.presets.map { if (it.id == id) it.copy(name = clean) else it })
    }

    override suspend fun deletePreset(id: String) = change { current ->
        current.copy(presets = current.presets.filterNot { it.id == id })
    }

    override suspend fun warm(choices: Collection<FilterChoice>) = withContext(io) {
        for (choice in choices) lut(choice)
    }

    /** Applies [edit] under the lock and stores the result if it changed anything. */
    private suspend fun change(edit: (LookIndex) -> LookIndex) = withContext(io) {
        loaded.join()
        mutex.withLock {
            val next = edit(index)
            if (next != index) commit(next)
        }
    }

    /** Writes [next] to disk first, so the lists never show what was not stored. */
    private fun commit(next: LookIndex) {
        AtomicFileWriter.write(indexFile, json.encodeToString(LookIndex.serializer(), next).toByteArray(Charsets.UTF_8))
        show(next)
    }

    private fun show(next: LookIndex) {
        index = next
        _luts.value = next.luts
        _presets.value = next.presets
    }

    /** The stored table [id] names, or null when there is none or it no longer parses. */
    private fun importedLut(id: String): Lut3d? {
        if (!ID.matches(id)) return null
        synchronized(parsed) { parsed[id]?.let { return it } }
        val lut = try {
            CubeLutParser.parse(lutFile(id).readText(Charsets.UTF_8)).lut.resampled()
        } catch (_: IOException) {
            return null
        } catch (_: InvalidLutException) {
            return null
        }
        synchronized(parsed) { parsed[id] = lut }
        return lut
    }

    private fun lutFile(id: String) = File(lutDir, "$id.cube")

    private fun readIndex(): LookIndex = try {
        if (indexFile.isFile) json.decodeFromString(LookIndex.serializer(), indexFile.readText(Charsets.UTF_8)) else LookIndex()
    } catch (_: Exception) {
        LookIndex()
    }

    private fun cleanName(name: String?): String? =
        name?.trim()?.take(LookLibrary.MAX_NAME)?.trim()?.takeIf { it.isNotEmpty() }

    private companion object {
        const val INDEX = "library.json"
        const val CACHED_LUTS = 6
        const val DEFAULT_NAME = "Look"
        val ID = Regex("[A-Za-z0-9_-]{1,64}")
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
        }
    }
}

/** Up to [limit] bytes from here on; InputStream.readNBytes does this only from Android 13. */
private fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream(minOf(limit, READ_BUFFER_BYTES))
    val buffer = ByteArray(READ_BUFFER_BYTES)
    var total = 0
    while (total < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - total))
        if (count < 0) break
        out.write(buffer, 0, count)
        total += count
    }
    return out.toByteArray()
}

private const val READ_BUFFER_BYTES = 64 * 1024
