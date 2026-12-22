package com.frameflow.studio.core.testing

import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.data.looks.LutImport
import com.frameflow.studio.core.data.looks.SavedLut
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A looks library in memory. Imports answer [nextImport] when it is set, else add a look named
 * after the file whose table is [importedTable]; [warmed] records what was warmed.
 */
class FakeLookLibrary : LookLibrary {
    override val luts = MutableStateFlow(emptyList<SavedLut>())
    override val presets = MutableStateFlow(emptyList<ColorPreset>())

    var nextImport: LutImport? = null
    var importedTable: Lut3d = Lut3d.identity()
    val tables = mutableMapOf<String, Lut3d>()
    val imported = mutableListOf<String>()
    val warmed = mutableListOf<FilterChoice>()
    private var nextId = 0
    private var now = 0L

    override fun lut(choice: FilterChoice): Lut3d? = when {
        choice.id.startsWith(FilterChoice.BUILTIN_PREFIX) -> BuiltInLooks.lut(choice.id.removePrefix(FilterChoice.BUILTIN_PREFIX))
        choice.id.startsWith(FilterChoice.LUT_PREFIX) -> tables[choice.id.removePrefix(FilterChoice.LUT_PREFIX)]
        else -> null
    }

    override suspend fun importLut(uri: String, fallbackName: String): LutImport {
        imported += uri
        nextImport?.let { return it }
        if (luts.value.size >= LookLibrary.MAX_LUTS) return LutImport.Full
        val lut = SavedLut("lut${++nextId}", fallbackName.substringBeforeLast('.').take(LookLibrary.MAX_NAME), ++now)
        tables[lut.id] = importedTable
        luts.value = listOf(lut) + luts.value
        return LutImport.Imported(lut)
    }

    override suspend fun renameLut(id: String, name: String) {
        val clean = name.trim().take(LookLibrary.MAX_NAME).ifEmpty { return }
        luts.value = luts.value.map { if (it.id == id) it.copy(name = clean) else it }
    }

    override suspend fun deleteLut(id: String) {
        tables -= id
        luts.value = luts.value.filterNot { it.id == id }
    }

    override suspend fun savePreset(name: String, grade: ColorGrade): ColorPreset? {
        if (!grade.isValid || presets.value.size >= LookLibrary.MAX_PRESETS) return null
        val preset = ColorPreset("preset${++nextId}", name.trim().take(LookLibrary.MAX_NAME).ifEmpty { "Look" }, grade, ++now)
        presets.value = listOf(preset) + presets.value
        return preset
    }

    override suspend fun renamePreset(id: String, name: String) {
        val clean = name.trim().take(LookLibrary.MAX_NAME).ifEmpty { return }
        presets.value = presets.value.map { if (it.id == id) it.copy(name = clean) else it }
    }

    override suspend fun deletePreset(id: String) {
        presets.value = presets.value.filterNot { it.id == id }
    }

    override suspend fun warm(choices: Collection<FilterChoice>) {
        warmed += choices
    }
}
