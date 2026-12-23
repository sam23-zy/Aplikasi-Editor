package com.frameflow.studio.feature.editor.transitions

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.trimClip
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Clips c1, c2 and c3 of 5 s, 3 s and 2 s: the boundary before c2 holds up to 1.5 s, the one before c3 up to 1 s. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorTransitionsTest : EditorTestRig() {
    private fun EditorViewModel.transitionInto(id: String): Transition? = clip(id).clip.transitionIn

    @Test
    fun choosingAKindSetsItAtTheDefaultLength() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.openTransition("c2")

        assertEquals(EditorTool.TRANSITION, viewModel.uiState.value.tool)
        assertEquals(TransitionPanelUi("c2", current = null, limitUs = 1_500_000, canApplyToAll = false), viewModel.uiState.value.transitionPanel)
        // The boundary is not saved as a selection, and no clip stays selected behind the panel.
        assertNull(viewModel.uiState.value.selectedClipId)

        viewModel.setTransition("c2", Transition(TransitionKind.DISSOLVE))

        assertEquals(Transition(TransitionKind.DISSOLVE, Transition.DEFAULT_US), viewModel.transitionInto("c2"))
        assertEquals(Transition(TransitionKind.DISSOLVE, 500_000), viewModel.uiState.value.transitionPanel?.current)
        // The clips overlap by the transition, so the project is that much shorter.
        assertEquals(9_500_000, viewModel.uiState.value.durationUs)
        assertTrue(viewModel.uiState.value.transitionPanel!!.canApplyToAll)
    }

    @Test
    fun durationIsClampedToTheLimit() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c3")
        assertEquals(1_000_000, viewModel.uiState.value.transitionPanel?.limitUs)

        viewModel.setTransition("c3", Transition(TransitionKind.WIPE_LEFT, 2_000_000))

        assertEquals(Transition(TransitionKind.WIPE_LEFT, 1_000_000), viewModel.transitionInto("c3"))
        assertEquals(Transition(TransitionKind.WIPE_LEFT, 1_000_000), viewModel.uiState.value.transitionPanel?.current)
    }

    @Test
    fun applyToAllIsOneUndoStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c2")
        viewModel.setTransition("c2", Transition(TransitionKind.PUSH_UP, 1_200_000))

        viewModel.applyTransitionToAll(Transition(TransitionKind.PUSH_UP, 1_200_000))

        assertEquals(Transition(TransitionKind.PUSH_UP, 1_200_000), viewModel.transitionInto("c2"))
        // Each boundary gets as much of it as it holds.
        assertEquals(Transition(TransitionKind.PUSH_UP, 1_000_000), viewModel.transitionInto("c3"))
        // Every boundary has it now: applying it again would change nothing.
        assertFalse(viewModel.uiState.value.transitionPanel!!.canApplyToAll)

        viewModel.undo()
        assertEquals(Transition(TransitionKind.PUSH_UP, 1_200_000), viewModel.transitionInto("c2"))
        assertNull(viewModel.transitionInto("c3"))
        viewModel.undo()
        assertNull(viewModel.transitionInto("c2"))
        assertEquals(EditorTool.TRANSITION, viewModel.uiState.value.tool)
    }

    @Test
    fun previewPlaysAroundTheBoundaryThenPauses() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c2")
        // c2 now starts at 4.5 s: the clips overlap from 4.5 s to 5 s.
        viewModel.setTransition("c2", Transition(TransitionKind.DISSOLVE))

        viewModel.previewTransition("c2")

        assertEquals(4_000_000, player.seeks.last())
        assertEquals(4_000_000, viewModel.uiState.value.playheadUs)
        assertTrue(player.state.value.isPlaying)
        player.state.update { it.copy(positionUs = 5_200_000) }
        assertTrue(player.state.value.isPlaying)
        player.state.update { it.copy(positionUs = 5_500_000) }
        assertFalse(player.state.value.isPlaying)
    }

    @Test
    fun previewWaitsForTheTransitionJustChosen() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c2")
        player.readyOnLoad = false

        viewModel.setTransition("c2", Transition(TransitionKind.SPIN))
        viewModel.previewTransition("c2")

        // The preview is still getting the spin ready: playing now would show the cut it had.
        assertFalse(player.state.value.isPlaying)
        assertTrue(player.seeks.isEmpty())
        player.state.update { it.copy(ready = true) }
        assertEquals(4_000_000, player.seeks.last())
        assertTrue(player.state.value.isPlaying)
    }

    @Test
    fun playingAgainIsNotCutShortByAnEarlierPreview() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c2")
        viewModel.setTransition("c2", Transition(TransitionKind.DISSOLVE))
        viewModel.previewTransition("c2")

        viewModel.togglePlay()
        viewModel.togglePlay()
        player.state.update { it.copy(positionUs = 5_600_000) }

        assertTrue(player.state.value.isPlaying)
    }

    @Test
    fun deletingANeighbourClosesThePanel() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c2")

        // c2 is the first clip now: there is no boundary before it.
        viewModel.removeClip("c1")

        assertNull(viewModel.uiState.value.tool)
        assertNull(viewModel.uiState.value.transitionPanel)
    }

    @Test
    fun selectingAClipClosesThePanel() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTransition("c2")

        viewModel.selectClip("c3")

        assertNull(viewModel.uiState.value.tool)
        assertNull(viewModel.uiState.value.transitionPanel)
    }

    @Test
    fun noPanelWhereNoTransitionFits() = runTest {
        // c2 is cut to 0.15 s: neither of its boundaries holds 0.1 s.
        repository.put(threeClips().trimClip("c2", TrimEdge.END, -2_850_000, nowMillis = 1))
        val viewModel = viewModel()

        // Nothing comes before c1, and there is no clip "nope".
        for (id in listOf("c1", "c2", "c3", "nope")) {
            viewModel.openTransition(id)
            assertNull(viewModel.uiState.value.tool, id)
        }
    }
}
