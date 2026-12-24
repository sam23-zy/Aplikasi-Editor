package com.frameflow.studio.core.data.templates

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.project.AtomicFileWriter
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCodec
import com.frameflow.studio.core.model.isValid
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Saved templates as files in `filesDir/templates`: `<id>.json` holds
 * `{"savedAtMillis":…,"template":{…}}` and `<id>.poster` a copy of the poster. Every write goes
 * through a temporary file, so a crash leaves the old file or the new one. A file that does not
 * decode, holds a template that is not valid or one from a newer version, or is not named after
 * its template, is skipped and left where it is.
 */
@Singleton
class FileTemplateStore @Inject constructor(
    dirs: MediaDirectories,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    private val clock: Clock,
) : TemplateStore {
    private val root = dirs.templates
    private val mutex = Mutex()
    private val list = MutableStateFlow<List<SavedTemplate>?>(null)

    override val saved: Flow<List<SavedTemplate>> = flow {
        if (list.value == null) mutex.withLock { current() }
        emitAll(list.filterNotNull())
    }

    override suspend fun save(template: Template, poster: File?): TemplateSave = mutex.withLock {
        if (!template.isValid) return@withLock TemplateSave.Failed
        val current = current()
        val others = current.filterNot { it.template.id == template.id }
        if (others.size >= TemplateStore.MAX_TEMPLATES) return@withLock TemplateSave.Full
        val savedAtMillis = clock.nowMillis()
        val kept = try {
            withContext(io) { write(template, savedAtMillis, poster, replacing = others.size < current.size) }
        } catch (_: IOException) {
            return@withLock TemplateSave.Failed
        }
        list.value = newestFirst(others + kept)
        TemplateSave.Saved(template.id)
    }

    override suspend fun rename(id: String, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > Template.MAX_NAME) return false
        return mutex.withLock {
            val current = current()
            val entry = current.firstOrNull { it.template.id == id } ?: return@withLock false
            val renamed = entry.template.copy(name = trimmed)
            try {
                withContext(io) { AtomicFileWriter.write(jsonFile(id), encode(renamed, entry.savedAtMillis)) }
            } catch (_: IOException) {
                return@withLock false
            }
            list.value = current.map { if (it.template.id == id) it.copy(template = renamed) else it }
            true
        }
    }

    override suspend fun delete(id: String) {
        mutex.withLock {
            val current = current()
            if (current.none { it.template.id == id }) return@withLock
            val gone = withContext(io) {
                val json = jsonFile(id)
                (json.delete() || !json.exists()).also { if (it) posterFile(id).delete() }
            }
            if (gone) list.value = current.filterNot { it.template.id == id }
        }
    }

    /** The list, read from the phone the first time. Called with [mutex] held. */
    private suspend fun current(): List<SavedTemplate> = list.value ?: withContext(io) { read() }.also { list.value = it }

    private fun read(): List<SavedTemplate> {
        val files = root.listFiles { file -> file.isFile && file.name.endsWith(JSON) } ?: return emptyList()
        return newestFirst(files.mapNotNull(::decode))
    }

    private fun decode(file: File): SavedTemplate? {
        val text = try {
            file.readText()
        } catch (_: IOException) {
            return null
        }
        val element = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val savedAtMillis = runCatching { element["savedAtMillis"]?.jsonPrimitive?.longOrNull }.getOrNull() ?: return null
        val template = element["template"]?.let { TemplateCodec.decode(it.toString()) } ?: return null
        if (file.name != template.id + JSON) return null
        return SavedTemplate(template, savedAtMillis, posterFile(template.id).takeIf { it.isFile })
    }

    /**
     * Writes [template]'s files: the poster first, then the template. A poster that cannot be read
     * is left out; when the template cannot be written, a poster made for it goes too.
     */
    private fun write(template: Template, savedAtMillis: Long, poster: File?, replacing: Boolean): SavedTemplate {
        val posterFile = posterFile(template.id)
        val bytes = poster?.takeIf { it.isFile }?.let { file ->
            try {
                file.readBytes()
            } catch (_: IOException) {
                null
            }
        }
        try {
            if (bytes != null) AtomicFileWriter.write(posterFile, bytes)
            AtomicFileWriter.write(jsonFile(template.id), encode(template, savedAtMillis))
        } catch (e: IOException) {
            if (!replacing) posterFile.delete()
            AtomicFileWriter.tempFileFor(posterFile).delete()
            AtomicFileWriter.tempFileFor(jsonFile(template.id)).delete()
            throw e
        }
        if (bytes == null) posterFile.delete()
        return SavedTemplate(template, savedAtMillis, posterFile.takeIf { bytes != null })
    }

    private fun encode(template: Template, savedAtMillis: Long): ByteArray = buildJsonObject {
        put("savedAtMillis", savedAtMillis)
        put("template", Json.parseToJsonElement(TemplateCodec.encode(template)))
    }.toString().toByteArray()

    private fun jsonFile(id: String) = File(root, id + JSON)

    private fun posterFile(id: String) = File(root, id + POSTER)

    private fun newestFirst(templates: List<SavedTemplate>): List<SavedTemplate> =
        templates.sortedWith(compareByDescending<SavedTemplate> { it.savedAtMillis }.thenBy { it.template.id })

    private companion object {
        const val JSON = ".json"
        const val POSTER = ".poster"
    }
}
