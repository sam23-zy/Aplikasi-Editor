package com.frameflow.studio.feature.editor.effects

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorEffectsTest : EditorTestRig() {
    @Test
    fun effectsAreOneUndoStep() = runTest {
        repository.put(layered(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.EFFECTS)

        viewModel.setEffects("c1", listOf(EffectChoice(EffectKind.GLOW)))
        viewModel.setEffects("c1", listOf(EffectChoice(EffectKind.GLOW, 0.9f), EffectChoice(EffectKind.VHS)))

        assertEquals(listOf(EffectChoice(EffectKind.GLOW, 0.9f), EffectChoice(EffectKind.VHS)), viewModel.layer("c1").effects)
        viewModel.undo()
        assertEquals(listOf(EffectChoice(EffectKind.GLOW)), viewModel.layer("c1").effects, "the second change is its own step")
        viewModel.undo()
        assertEquals(emptyList(), viewModel.layer("c1").effects)
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals(EditorTool.EFFECTS, viewModel.uiState.value.tool, "the panel stays open through undo")
    }

    @Test
    fun effectsToolShowsForMainClipsAndOverlays() = runTest {
        repository.put(layered(EditorState(playheadUs = 3_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.EFFECTS)
        assertEquals(EditorTool.EFFECTS, viewModel.uiState.value.tool, "a main clip")

        viewModel.selectClip("p1")
        viewModel.openTool(EditorTool.EFFECTS)
        assertEquals(EditorTool.EFFECTS, viewModel.uiState.value.tool, "an overlay")
        viewModel.setEffects("p1", listOf(EffectChoice(EffectKind.WAVE, 0.3f)))
        assertEquals(listOf(EffectChoice(EffectKind.WAVE, 0.3f)), viewModel.layer("p1").effects)

        viewModel.selectClip("m1")
        assertNull(viewModel.uiState.value.tool, "the panel closes for a sound")
        viewModel.openTool(EditorTool.EFFECTS)
        assertNull(viewModel.uiState.value.tool, "a sound has no picture")
        viewModel.setEffects("m1", listOf(EffectChoice(EffectKind.BLUR)))
        assertEquals(emptyList(), viewModel.layer("m1").effects)
    }

    @Test
    fun fourthEffectSaysUpToThree() = runTest {
        val three = listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.GLOW), EffectChoice(EffectKind.FILM))
        repository.put(layered(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.EFFECTS)
        viewModel.setEffects("c1", three)

        viewModel.effects.test {
            viewModel.effectsFull()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.EffectsFull), awaitItem())
        }
        viewModel.setEffects("c1", three + EffectChoice(EffectKind.WAVE))

        assertEquals(three, viewModel.layer("c1").effects, "a fourth is never kept")
    }

    private fun photo(n: Int) = MediaAsset("i$n", "content://media/external/images/media/$n", MediaKind.IMAGE, "IMG_$n.jpg", width = 1600, height = 900)

    /** Three clips (10 s), photo p1 over them from 2 s to 5 s, and song m1 under them from the start. */
    private fun layered(editorState: EditorState): ProjectDocument =
        threeClips()
            .addOverlay(photo(20), atUs = 2_000_000, newId = "p1", newTrackId = { "ov1" }, nowMillis = 1)
            .addAudio(song(30, seconds = 4), atUs = 0, newId = "m1", newTrackId = { "s1" }, nowMillis = 1)
            .withEditorState(editorState)

    /** A clip on any track, as saved. */
    private fun EditorViewModel.layer(id: String): Clip =
        repository.activeSession("p1")!!.document.value.timeline.clips.single { it.id == id }
}
