package com.frameflow.studio.feature.templates

import android.graphics.Typeface
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.fonts.FontLibrary
import com.frameflow.studio.core.data.templates.SavedTemplate
import com.frameflow.studio.core.data.templates.TemplateCatalog
import com.frameflow.studio.core.data.templates.TemplateStore
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCategory
import com.frameflow.studio.core.model.TextStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A chip of the Templates tab: the person's own templates, or one category of the library. */
sealed interface TemplateChip {
    data object Mine : TemplateChip

    data class Of(val category: TemplateCategory) : TemplateChip
}

/**
 * What a poster draws: the template's two colours as a vertical gradient, its name in [fontId]
 * (its first text's font, or Sans), its length and the number of clips the person adds, [slots];
 * a saved template's [image] goes under the name.
 */
data class TemplatePoster(
    val id: String,
    val name: String,
    val top: Long,
    val bottom: Long,
    val fontId: String,
    val lengthUs: Long,
    val slots: Int,
    val image: File?,
    val mine: Boolean,
)

/** The Templates tab: its [chips], the one [selected], its [posters], and the typefaces loaded for them by font id. */
data class TemplatesUiState(
    val chips: List<TemplateChip>,
    val selected: TemplateChip,
    val posters: List<TemplatePoster>,
    val faces: Map<String, Typeface>,
)

/**
 * The library by category, with the person's saved templates first while there are any. The first
 * chip is selected until the person picks another; their pick is kept across process death, and
 * when it is My templates and the last saved one goes, Trending is shown.
 */
@HiltViewModel
class TemplatesViewModel @Inject constructor(
    private val catalog: TemplateCatalog,
    private val store: TemplateStore,
    private val fonts: FontLibrary,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val faces = MutableStateFlow<Map<String, Typeface>>(emptyMap())

    private val shown = combine(catalog.saved, savedState.getStateFlow<String?>(KEY_CHIP, null)) { saved, picked ->
        val chips = if (saved.isEmpty()) CATEGORIES else listOf(TemplateChip.Mine) + CATEGORIES
        val selected = picked?.let(::chipOf)?.takeIf { it in chips } ?: chips.first()
        val posters = when (selected) {
            TemplateChip.Mine -> saved.map { it.poster() }
            is TemplateChip.Of -> catalog.builtIn.filter { it.category == selected.category }.map { it.poster(image = null, mine = false) }
        }
        Shown(chips, selected, posters)
    }.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    val uiState: StateFlow<TemplatesUiState> = combine(shown, faces) { shown, faces ->
        TemplatesUiState(shown.chips, shown.selected, shown.posters, faces)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TemplatesUiState(emptyList(), DEFAULT, emptyList(), emptyMap()))

    init {
        viewModelScope.launch {
            shown.map { shown -> shown.posters.mapTo(HashSet()) { it.fontId } }.distinctUntilChanged().collectLatest { fontIds ->
                val missing = fontIds - faces.value.keys
                if (missing.isEmpty()) return@collectLatest
                fonts.warm(missing)
                val loaded = missing.mapNotNull { id -> fonts.typeface(id)?.let { id to it } }
                faces.update { it + loaded }
            }
        }
    }

    fun select(chip: TemplateChip) {
        savedState[KEY_CHIP] = chip.key
    }

    fun rename(id: String, name: String) {
        viewModelScope.launch { store.rename(id, name) }
    }

    fun delete(id: String) {
        viewModelScope.launch { store.delete(id) }
    }

    private class Shown(val chips: List<TemplateChip>, val selected: TemplateChip, val posters: List<TemplatePoster>)

    private companion object {
        const val KEY_CHIP = "templates_chip"
        const val MINE = "mine"
        val DEFAULT = TemplateChip.Of(TemplateCategory.TRENDING)
        val CATEGORIES: List<TemplateChip> = TemplateCategory.entries.map { TemplateChip.Of(it) }

        val TemplateChip.key: String
            get() = when (this) {
                TemplateChip.Mine -> MINE
                is TemplateChip.Of -> category.name
            }

        fun chipOf(key: String): TemplateChip? =
            if (key == MINE) TemplateChip.Mine else TemplateCategory.entries.firstOrNull { it.name == key }?.let { TemplateChip.Of(it) }

        fun SavedTemplate.poster() = template.poster(image = poster, mine = true)

        fun Template.poster(image: File?, mine: Boolean) = TemplatePoster(
            id = id,
            name = name,
            top = colors.top,
            bottom = colors.bottom,
            fontId = texts.firstOrNull()?.style?.fontId ?: TextStyle.SANS,
            lengthUs = lengthUs(),
            slots = mediaSlots,
            image = image,
            mine = mine,
        )
    }
}
