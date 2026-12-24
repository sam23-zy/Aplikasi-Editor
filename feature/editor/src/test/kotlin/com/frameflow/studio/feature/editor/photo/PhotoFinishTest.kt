package com.frameflow.studio.feature.editor.photo

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.R
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** A photo's effects, border and perspective in the editor's view model. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class PhotoFinishTest : EditorTestRig() {
    private val picture = MediaAsset(
        id = "a1",
        uri = "content://media/external/images/media/1",
        kind = MediaKind.IMAGE,
        displayName = "IMG_1.jpg",
        width = 4000,
        height = 3000,
    )

    private fun photoProject(edit: PhotoEdit = PhotoEdit()): ProjectDocument =
        document(ProjectType.PHOTO).copy(assets = listOf(picture), photo = edit)

    private fun saved(): PhotoEdit = repository.activeSession("p1")!!.document.value.photo

    @Test
    fun effectsAreOneUndoStep() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.EFFECTS)
        assertEquals(EditorTool.EFFECTS, viewModel.uiState.value.tool, "a photo has the Effects panel")

        viewModel.setPhotoEffects(listOf(EffectChoice(EffectKind.FILM)))
        viewModel.setPhotoEffects(listOf(EffectChoice(EffectKind.FILM, 0.8f), EffectChoice(EffectKind.LIGHT_LEAK)))
        viewModel.setPhotoEffects(listOf(EffectChoice(EffectKind.WAVE)))

        assertEquals(listOf(EffectChoice(EffectKind.FILM, 0.8f), EffectChoice(EffectKind.LIGHT_LEAK)), saved().effects, "a moving effect is never kept")
        viewModel.undo()
        assertEquals(listOf(EffectChoice(EffectKind.FILM)), saved().effects, "the second change is its own step")
        viewModel.undo()
        assertEquals(emptyList(), saved().effects)
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals(EditorTool.EFFECTS, viewModel.uiState.value.tool, "the panel stays open through undo")
        assertEquals(emptyList(), viewModel.uiState.value.photoEditor!!.edit.effects)
    }

    @Test
    fun aFullPhotoSaysItsOwnLimit() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.EFFECTS)

        viewModel.effects.test {
            viewModel.effectsFull()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoEffectsFull), awaitItem(), "a photo is not a clip")
        }
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Up to 3 effects on a photo", resources.getQuantityString(R.plurals.photo_message_effects_full, 3, 3))
    }

    @Test
    fun borderIsOneStepEachAndOffRemovesIt() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.BORDER)
        assertEquals(EditorTool.BORDER, viewModel.uiState.value.tool)

        viewModel.setPhotoBorder(PhotoBorder())
        viewModel.setPhotoBorder(PhotoBorder(width = 0.3f, colorArgb = 0xFF000000.toInt()))
        assertEquals(PhotoBorder(width = PhotoBorder.MAX_WIDTH, colorArgb = 0xFF000000.toInt()), saved().border, "at most 20%")
        viewModel.setPhotoBorder(null)
        assertNull(saved().border)

        viewModel.undo()
        assertEquals(PhotoBorder(width = PhotoBorder.MAX_WIDTH, colorArgb = 0xFF000000.toInt()), saved().border)
        viewModel.undo()
        assertEquals(PhotoBorder(), saved().border)
    }

    @Test
    fun perspectiveIsOneStepEach() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CROP)

        viewModel.setPhotoPerspective(Perspective(vertical = 0.3f))
        viewModel.setPhotoPerspective(Perspective(vertical = 0.3f, horizontal = -2f))

        assertEquals(Perspective(vertical = 0.3f, horizontal = -1f), saved().perspective, "kept in range")
        assertEquals(Perspective(vertical = 0.3f, horizontal = -1f), viewModel.uiState.value.photoEditor!!.spec!!.perspective, "the canvas draws it")
        viewModel.undo()
        assertEquals(Perspective(vertical = 0.3f), saved().perspective)
        assertEquals(EditorTool.CROP, viewModel.uiState.value.tool)
    }

    @Test
    fun aMissingPhotoTakesNoFinish() = runTest {
        repository.put(photoProject())
        access.unreadable += picture.uri
        val viewModel = viewModel()

        for (tool in listOf(EditorTool.EFFECTS, EditorTool.BORDER, EditorTool.TEXT)) {
            viewModel.openTool(tool)
            assertNull(viewModel.uiState.value.tool, "$tool needs the photo")
        }
    }
}
