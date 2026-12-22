package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.model.FilterChoice
import javax.inject.Inject

/**
 * Finds the table for a look. May read files, so call it off the main thread. Null when the look
 * is not on this device (an imported look that was deleted, or came with a project from another
 * phone): the picture is then drawn without it.
 */
fun interface LutSource {
    fun lut(choice: FilterChoice): Lut3d?
}

/** The app's own looks only. */
class BuiltInLutSource @Inject constructor() : LutSource {
    override fun lut(choice: FilterChoice): Lut3d? =
        if (choice.id.startsWith(FilterChoice.BUILTIN_PREFIX)) BuiltInLooks.lut(choice.id.removePrefix(FilterChoice.BUILTIN_PREFIX)) else null
}
