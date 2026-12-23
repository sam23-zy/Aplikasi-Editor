package com.frameflow.studio.core.data.fonts

import com.frameflow.studio.core.media.text.FontSource
import kotlinx.coroutines.flow.StateFlow

/** A font the user imported; titles name it `font:<id>`. */
data class UserFont(val id: String, val name: String, val addedAtMillis: Long)

/** What importing a font file came to. */
sealed interface FontImport {
    data class Imported(val font: UserFont) : FontImport

    /** Larger than [FontLibrary.MAX_BYTES]. */
    data object TooLarge : FontImport

    /** Not a TrueType or OpenType font, or one this phone cannot read. */
    data object NotAFont : FontImport

    /** The library already holds [FontLibrary.MAX_FONTS]. */
    data object Full : FontImport

    /** The file could not be read, or not be kept. */
    data object Unreadable : FontImport
}

/**
 * The fonts the user imported, kept as copies in the app's files (so the picked file may go), and
 * the phone's own; as a [FontSource] it finds both by their font ids. Newest first.
 */
interface FontLibrary : FontSource {
    val fonts: StateFlow<List<UserFont>>

    /** Copies the font at [uri] into the library, named after [displayName] without its extension. */
    suspend fun import(uri: String, displayName: String?): FontImport

    /** Removes font [id] and its file; titles that use it are drawn in Sans. */
    suspend fun delete(id: String)

    companion object {
        const val MAX_FONTS = 50
        const val MAX_BYTES = 30 * 1024 * 1024
        const val MAX_NAME = 60
    }
}
