package com.frameflow.studio.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.data.templates.TemplateSave
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.replaceClipMedia
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** Replace (the gallery's REPLACE_CLIP, through the session) and Save as template, from the editor's side. */
@RunWith(AndroidJUnit4::class)
class ReplaceAndTemplateTest : EditorTestRig() {

    @Test
    fun replaceAsksTheGalleryForTheSelectedClip() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.effects.test {
            // Nothing selected: nothing to replace.
            viewModel.replaceClip()
            expectNoEvents()

            viewModel.selectClip("c2")
            assertTrue(Tool.REPLACE in toolsFor(viewModel.uiState.value.selection), "a main clip can be replaced")
            viewModel.replaceClip()

            assertEquals(EditorEffect.ReplaceClip(projectId = "p1", clipId = "c2"), awaitItem())
        }
    }

    @Test
    fun replaceIsOneUndoStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val before = viewModel.clip("c2").clip

        // What the gallery does in REPLACE_CLIP mode, through the open session.
        repository.activeSession("p1")!!.edit { it.replaceClipMedia("c2", video(9, seconds = 8), nowMillis = 2)!! }
        assertEquals("a9", viewModel.clip("c2").assetId)
        assertTrue(viewModel.uiState.value.canUndo)

        viewModel.undo()

        val restored = viewModel.clip("c2")
        assertEquals("a2", restored.assetId)
        assertEquals(before.sourceStartUs to before.sourceEndUs, restored.clip.sourceStartUs to restored.clip.sourceEndUs)
        assertEquals(before.durationUs, restored.durationUs)
        assertFalse(viewModel.uiState.value.canUndo, "one step, no more")
        val assets = repository.activeSession("p1")!!.document.value.assets.map { it.id }
        assertEquals(listOf("a1", "a2", "a3"), assets, "the old media is back and the new one gone")
    }

    @Test
    fun saveAsTemplateStoresATemplateWithThePoster() = runTest {
        repository.put(threeClips())
        repository.setThumbnail("p1", byteArrayOf(1, 2, 3))
        val viewModel = viewModel()

        viewModel.openSaveAsTemplate()
        assertEquals(SaveTemplateDialog(name = "Trip", tooMany = false), viewModel.uiState.value.saveTemplate)

        viewModel.effects.test {
            viewModel.saveAsTemplate("Road trip")

            assertEquals(EditorEffect.ShowMessage(EditorMessage.TemplateSaved), awaitItem())
        }
        assertNull(viewModel.uiState.value.saveTemplate, "the dialog closes")
        val saved = templates.saved.value.single().template
        assertEquals("Road trip", saved.name)
        assertTrue(saved.id.startsWith("mine-"), saved.id)
        assertEquals(3, saved.slots.size)
        assertEquals(listOf<File?>(File("/thumbnails/p1.jpg")), templates.posters)
    }

    @Test
    fun saveAsTemplateWhenFullSaysSo() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        templates.nextSave = TemplateSave.Full

        viewModel.effects.test {
            viewModel.openSaveAsTemplate()
            viewModel.saveAsTemplate("Trip")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.TemplatesFull), awaitItem())

            templates.nextSave = TemplateSave.Failed
            viewModel.openSaveAsTemplate()
            viewModel.saveAsTemplate("Trip")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.TemplateSaveFailed), awaitItem())
        }
        assertEquals(listOf<File?>(null, null), templates.posters, "a project without a thumbnail has no poster")
    }

    @Test
    fun aLongNameIsCutToATemplateNameWithoutSplittingACharacter() = runTest {
        // 59 letters, then an emoji of two UTF-16 units across the 60th: the cut keeps the letters.
        val letters = "a".repeat(Template.MAX_NAME - 1)
        repository.put(project(video(1, seconds = 3), name = "$letters\uD83C\uDF89 and the rest"))
        val viewModel = viewModel()

        viewModel.openSaveAsTemplate()
        assertEquals(letters, viewModel.uiState.value.saveTemplate?.name)

        viewModel.effects.test {
            viewModel.saveAsTemplate("b".repeat(Template.MAX_NAME - 1) + "\uD83C\uDF89")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.TemplateSaved), awaitItem())
        }
        assertEquals("b".repeat(Template.MAX_NAME - 1), templates.saved.value.single().template.name)
    }

    @Test
    fun theDialogKnowsWhenThereAreMoreClipsThanSlots() = runTest {
        val many = (1..Template.MAX_SLOTS + 1).map { video(it, seconds = 1) }
        repository.put(project(*many.toTypedArray()))
        val viewModel = viewModel()

        viewModel.openSaveAsTemplate()

        assertEquals(SaveTemplateDialog(name = "Trip", tooMany = true), viewModel.uiState.value.saveTemplate)
        viewModel.dismissSaveAsTemplate()
        assertNull(viewModel.uiState.value.saveTemplate)
    }

    @Test
    fun onlyAVideoWithMediaOnItsMainTrackCanBeATemplate() = runTest {
        repository.put(document())
        val viewModel = viewModel()
        assertFalse(viewModel.uiState.value.canSaveAsTemplate, "no clips")
        viewModel.openSaveAsTemplate()
        assertNull(viewModel.uiState.value.saveTemplate)

        repository.activeSession("p1")!!.edit {
            it.appendAssets(listOf(video(4, seconds = 4)), photoDurationUs = 3_000_000, newId = { "c4" }, nowMillis = 2)
        }
        assertTrue(viewModel.uiState.value.canSaveAsTemplate)
        assertEquals(ProjectType.VIDEO, viewModel.uiState.value.type)
    }
}
