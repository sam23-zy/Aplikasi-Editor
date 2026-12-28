package com.frameflow.studio.feature.aistudio.generate

import com.frameflow.studio.core.media.export.GallerySaver
import com.frameflow.studio.core.media.export.SavedKind
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Copies a made picture, song or video into the phone's gallery. */
interface ResultSaver {
    /**
     * Copies [file] into the FRAMEFLOW folder of [kind] (Pictures, Music or Movies) as
     * [displayName]; the new item's uri, or null when it could not be saved.
     */
    suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String?
}

/** Saves through the gallery: MediaStore on Android 10 and higher, the public folder before. */
internal class GalleryResultSaver @Inject constructor(private val gallery: GallerySaver) : ResultSaver {
    override suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String? = try {
        gallery.save(file, displayName, mimeType, kind).toString()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // No room, no storage access on Android 8 and 9, or a gallery that would not take it.
        null
    }
}

/** The names results are saved under. */
internal object GeneratedNames {
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    /** `FRAMEFLOW-<what>-<yyyyMMdd-HHmmss>.<extension>`, for the moment [millis] in [zone]. */
    fun of(what: String, extension: String, millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "FRAMEFLOW-$what-${STAMP.format(Instant.ofEpochMilli(millis).atZone(zone))}.$extension"

    /** A job's title: the first 40 characters of its [prompt], with no space left at the end. */
    fun title(prompt: String): String = prompt.take(TITLE_LENGTH).trimEnd()

    private const val TITLE_LENGTH = 40
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class GenerateModule {
    @Binds
    abstract fun resultSaver(saver: GalleryResultSaver): ResultSaver
}
