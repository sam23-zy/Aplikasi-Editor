package com.frameflow.studio.feature.aistudio.generate

import com.frameflow.studio.core.media.export.SavedKind
import java.io.File

/** Keeps a note of each file saved, or refuses them all while [fails]. */
internal class FakeResultSaver : ResultSaver {
    data class Saved(val displayName: String, val mimeType: String, val kind: SavedKind, val size: Long)

    val saved = mutableListOf<Saved>()
    var fails = false

    override suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String? {
        if (fails || !file.isFile) return null
        saved += Saved(displayName, mimeType, kind, file.length())
        return "content://media/external/${kind.name.lowercase()}/media/${saved.size}"
    }
}
