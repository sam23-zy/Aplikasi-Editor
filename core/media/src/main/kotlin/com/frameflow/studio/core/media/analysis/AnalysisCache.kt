package com.frameflow.studio.core.media.analysis

import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.MediaAsset
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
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

    fun keyOf(asset: MediaAsset): String {
        val text = "${asset.uri}|${asset.sizeBytes}|${asset.durationUs}|${asset.dateTakenMillis}"
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun get(key: String): MediaAnalysis? {
        val file = fileOf(key)
        if (!file.isFile) return null
        return try {
            json.decodeFromString(MediaAnalysis.serializer(), file.readText()).takeIf { it.version == MediaAnalysis.VERSION }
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

    fun put(key: String, analysis: MediaAnalysis) {
        var temp: File? = null
        try {
            dirs.analysis.mkdirs()
            temp = File.createTempFile("$TEMP_PREFIX$key", PART, dirs.analysis)
            temp.writeText(json.encodeToString(MediaAnalysis.serializer(), analysis))
            if (temp.renameTo(fileOf(key))) temp = null
        } catch (e: IOException) {
            // A cache that cannot be written is measured again next time.
        } finally {
            temp?.delete()
        }
    }

    /** The bytes the folder holds, beat grids and leftovers included. */
    fun sizeBytes(): Long = dirs.analysis.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun clear() {
        dirs.analysis.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun fileOf(key: String) = File(dirs.analysis, "$key$EXTENSION")

    private companion object {
        const val EXTENSION = ".json"
        const val PART = ".json.part"

        /** Temporary files need a name of at least three letters before their own part. */
        const val TEMP_PREFIX = "ff-"

        /** Every field written, the version included, so a later version can tell an old file. */
        val json = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    }
}
