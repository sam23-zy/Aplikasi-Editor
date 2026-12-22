package com.frameflow.studio.core.data.looks

import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** A `.cube` look the user imported; [id] names it in `FilterChoice.lut`. */
@Serializable
data class SavedLut(val id: String, val name: String, val addedAtMillis: Long)

/** What became of a `.cube` file the user picked. */
sealed interface LutImport {
    data class Imported(val lut: SavedLut) : LutImport

    /** The file is not a 3D look this app can use. */
    data class Refused(val reason: InvalidLutException.Reason) : LutImport

    /** The library already holds [LookLibrary.MAX_LUTS] looks. */
    data object Full : LutImport

    /** The file could not be read, or the copy could not be stored. */
    data object Unreadable : LutImport
}

/**
 * The user's own looks: imported `.cube` files and saved presets, kept with the app. It also
 * gives the colour table for any look a grade names, built-in or imported.
 */
interface LookLibrary : LutSource {
    /** Imported looks, newest first. */
    val luts: StateFlow<List<SavedLut>>

    /** Saved presets, newest first. */
    val presets: StateFlow<List<ColorPreset>>

    /** Copies the `.cube` file at [uri] into the library, named by its TITLE or else by [fallbackName]. */
    suspend fun importLut(uri: String, fallbackName: String): LutImport

    /** A blank name changes nothing; names are cut to [MAX_NAME] characters. */
    suspend fun renameLut(id: String, name: String)

    suspend fun deleteLut(id: String)

    /** The new preset, or null when the library is full or the grade is not valid. */
    suspend fun savePreset(name: String, grade: ColorGrade): ColorPreset?

    suspend fun renamePreset(id: String, name: String)

    suspend fun deletePreset(id: String)

    /**
     * Reads and keeps the tables [choices] name, on the IO dispatcher, so that [lut] (which may be
     * asked on the main thread while a preview is built) finds them ready.
     */
    suspend fun warm(choices: Collection<FilterChoice>)

    companion object {
        const val MAX_LUTS = 50
        const val MAX_PRESETS = 100
        const val MAX_NAME = 40
    }
}
