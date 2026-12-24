package com.frameflow.studio.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.data.templates.TemplateCatalog
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCategory
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.testing.FakeFontLibrary
import com.frameflow.studio.core.testing.FakeTemplateStore
import com.frameflow.studio.core.testing.MainDispatcherRule
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemplatesViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val store = FakeTemplateStore()
    private val fonts = FakeFontLibrary()
    private val categories = TemplateCategory.entries.map { TemplateChip.Of(it) }

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) = TemplatesViewModel(TemplateCatalog(store), store, fonts, savedState)

    private fun mine(n: Int): Template = TemplateLibrary.all[n].copy(id = "mine-$n", name = "Mine $n", category = null)

    @Test
    fun myTemplatesAppearsFirstOnlyWithSavedTemplates() = runTest {
        val viewModel = viewModel()
        assertEquals(categories, viewModel.uiState.value.chips)
        assertEquals(TemplateChip.Of(TemplateCategory.TRENDING), viewModel.uiState.value.selected)

        store.save(mine(1), poster = null)

        val state = viewModel.uiState.value
        assertEquals(listOf(TemplateChip.Mine) + categories, state.chips)
        // The first chip is selected until the person picks another.
        assertEquals(TemplateChip.Mine, state.selected)
        assertEquals(listOf("mine-1"), state.posters.map { it.id })
        assertTrue(state.posters.single().mine)
    }

    @Test
    fun chipsFilterThePosters() = runTest {
        store.save(mine(1), poster = null)
        val viewModel = viewModel()

        viewModel.select(TemplateChip.Of(TemplateCategory.GAMING))

        val state = viewModel.uiState.value
        assertEquals(TemplateChip.Of(TemplateCategory.GAMING), state.selected)
        assertEquals(listOf("Level Up", "Pixel Rush", "Victory Lap"), state.posters.map { it.name })
        assertTrue(state.posters.none { it.mine })
        viewModel.select(TemplateChip.Of(TemplateCategory.TRENDING))
        assertEquals(listOf("Beat Drop", "Glow Up", "Rapid Fire"), viewModel.uiState.value.posters.map { it.name })
    }

    @Test
    fun postersCarryTheirLookLengthAndSlots() = runTest {
        val beatDrop = TemplateLibrary.all.first()
        val image = File("poster.jpg")
        store.save(mine(4).copy(texts = emptyList()), image)
        val viewModel = viewModel()
        viewModel.select(TemplateChip.Of(TemplateCategory.TRENDING))

        val poster = viewModel.uiState.value.posters.first()
        assertEquals(
            TemplatePoster(
                id = beatDrop.id,
                name = beatDrop.name,
                top = beatDrop.colors.top,
                bottom = beatDrop.colors.bottom,
                fontId = beatDrop.texts.first().style.fontId,
                lengthUs = beatDrop.lengthUs(),
                slots = beatDrop.mediaSlots,
                image = null,
                mine = false,
            ),
            poster,
        )
        viewModel.select(TemplateChip.Mine)
        val saved = viewModel.uiState.value.posters.single()
        assertEquals(image, saved.image)
        assertEquals(TextStyle.SANS, saved.fontId)
    }

    @Test
    fun aPosterCountsTheClipsThePersonAdds() = runTest {
        val viewModel = viewModel()
        viewModel.select(TemplateChip.Of(TemplateCategory.INTRO_OUTRO))

        // Bold Intro opens on a title card, then takes one clip.
        val boldIntro = viewModel.uiState.value.posters.first { it.id == "bold-intro" }
        assertEquals(1, boldIntro.slots)
    }

    @Test
    fun theFacesOfThePostersAreLoaded() = runTest {
        val viewModel = viewModel()
        viewModel.select(TemplateChip.Of(TemplateCategory.GAMING))

        val state = viewModel.uiState.value
        val fontIds = state.posters.map { it.fontId }.toSet()
        assertTrue(fonts.warmed.flatten().toSet().containsAll(fontIds))
        assertEquals(fontIds.filter { fonts.typeface(it) != null }.toSet(), state.faces.keys.filter { it in fontIds }.toSet())
    }

    @Test
    fun renameAndDeleteReachTheStore() = runTest {
        store.save(mine(1), poster = null)
        store.save(mine(2), poster = null)
        val viewModel = viewModel()

        viewModel.rename("mine-1", "Our trip")
        viewModel.delete("mine-2")

        assertEquals(listOf("Our trip"), store.saved.value.map { it.template.name })
        assertEquals(listOf("Our trip"), viewModel.uiState.value.posters.map { it.name })
    }

    @Test
    fun deletingTheLastSavedTemplateSelectsTrending() = runTest {
        store.save(mine(1), poster = null)
        val viewModel = viewModel()
        viewModel.select(TemplateChip.Of(TemplateCategory.TRAVEL))
        viewModel.select(TemplateChip.Mine)

        viewModel.delete("mine-1")

        assertEquals(categories, viewModel.uiState.value.chips)
        assertEquals(TemplateChip.Of(TemplateCategory.TRENDING), viewModel.uiState.value.selected)
        assertEquals("Beat Drop", viewModel.uiState.value.posters.first().name)
    }

    @Test
    fun theChosenChipSurvivesProcessDeath() = runTest {
        store.save(mine(1), poster = null)
        val saved = SavedStateHandle()
        viewModel(saved).select(TemplateChip.Of(TemplateCategory.BIRTHDAY))

        val restored = viewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }))

        assertEquals(TemplateChip.Of(TemplateCategory.BIRTHDAY), restored.uiState.value.selected)
        assertEquals(listOf("Party Time", "Make a Wish", "Birthday Burst"), restored.uiState.value.posters.map { it.name })
        assertNull(restored.uiState.value.posters.firstOrNull { it.mine })
    }
}
