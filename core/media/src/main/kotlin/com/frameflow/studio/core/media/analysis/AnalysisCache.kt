package com.frameflow.studio.core.media.analysis

import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.MediaAsset
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Analyses kept in [MediaDirectories.analysis], one JSON file per media file, so a second look at
 * the same video is quick. A file is known by its URI, size, length and date taken. A file is
 * written whole to a temporary name and then renamed, so a write cut short never reads as an
 * analysis; one of another version, or one that does not parse, reads as missing. The folder also
 * holds music beat grids: its size and clearing cover everything in it.
 */
class AnalysisCache @Inject constructor(private val dirs: MediaDirectories) {

    fun keyOf(asset: MediaAsset): String = sha256("${asset.uri}|${asset.sizeBytes}|${asset.durationUs}|${asset.dateTakenMillis}")

    fun get(key: String): MediaAnalysis? =
        read(File(dirs.analysis, "$key$EXTENSION"), MediaAnalysis.serializer())?.takeIf { it.version == MediaAnalysis.VERSION }

    fun put(key: String, analysis: MediaAnalysis) = write(File(dirs.analysis, "$key$EXTENSION"), MediaAnalysis.serializer(), analysis)

    /**
     * The key of [asset]'s beat grid: its URI, size and length, and the version of the beat
     * tracker, so a grid an older tracker found is not reused.
     */
    fun beatsKeyOf(asset: MediaAsset): String = sha256("beats-v$BEATS_VERSION|${asset.uri}|${asset.sizeBytes}|${asset.durationUs}")

    fun getBeats(key: String): BeatGrid? = read(beatsFileOf(key), BeatGrid.serializer())

    fun putBeats(key: String, grid: BeatGrid) = write(beatsFileOf(key), BeatGrid.serializer(), grid)

    /** The bytes the folder holds, beat grids and leftovers included. */
    fun sizeBytes(): Long = dirs.analysis.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun clear() {
        dirs.analysis.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun beatsFileOf(key: String) = File(dirs.analysis, "$BEATS_PREFIX$key$EXTENSION")

    private fun <T> read(file: File, serializer: KSerializer<T>): T? {
        if (!file.isFile) return null
        return try {
            json.decodeFromString(serializer, file.readText())
        } catch (e: SerializationException) {
            file.delete()
            null
        } catch (e: IllegalArgumentException) {
            file.delete()
            null
        } catch (e: IOException) {
            null
        }
    }

    private fun <T> write(file: File, serializer: KSerializer<T>, value: T) {
        var temp: File? = null
        try {
            dirs.analysis.mkdirs()
            temp = File.createTempFile("$TEMP_PREFIX${file.nameWithoutExtension}", PART, dirs.analysis)
            temp.writeText(json.encodeToString(serializer, value))
            if (temp.renameTo(file)) temp = null
        } catch (e: IOException) {
            // A cache that cannot be written is measured again next time.
        } finally {
            temp?.delete()
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val EXTENSION = ".json"
        const val PART = ".json.part"
        const val BEATS_PREFIX = "beats-"

        /** Changes whenever the beat tracker finds beats differently. */
        const val BEATS_VERSION = 1

        /** Temporary files need a name of at least three letters before their own part. */
        const val TEMP_PREFIX = "ff-"

        /** Every field written, the version included, so a later version can tell an old file. */
        val json = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    }
}
