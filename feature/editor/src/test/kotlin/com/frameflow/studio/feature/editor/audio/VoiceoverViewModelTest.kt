package com.frameflow.studio.feature.editor.audio

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.engine.VoiceResult
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class VoiceoverViewModelTest : EditorTestRig() {
    private fun saved(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun soundLanes() = saved().timeline.tracks.filter { it.kind == TrackKind.AUDIO }

    @Test
    fun theToolOffersThePhonesVoicesAndOneInTheAppsLanguage() = runTest {
        locales.appLanguage = "ms"
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.VOICEOVER)

        assertEquals(EditorTool.VOICEOVER, viewModel.uiState.value.tool)
        val voiceover = assertNotNull(viewModel.uiState.value.voiceover)
        assertEquals(voiceMaker.voiceList, voiceover.voices)
        assertEquals("ms-my-1", voiceover.voiceId)
        assertFalse(voiceover.speaking)
    }

    @Test
    fun addPutsAVoiceoverAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        val making = CompletableDeferred<Unit>().also { voiceMaker.voiceoverGate = it }

        viewModel.addVoiceover("Welcome to the bay at sunset", "en-us-1", speed = 1.2f, pitch = 0.9f)
        assertEquals(EditorWork.MakingVoiceover, viewModel.uiState.value.work)
        making.complete(Unit)

        assertEquals(listOf(VoiceRequest("Welcome to the bay at sunset", "en-us-1", 1.2f, 0.9f)), voiceMaker.spoken)
        val clip = soundLanes().single().clips.single()
        assertEquals(2_000_000, clip.startUs, "at the playhead")
        assertEquals(2_000_000, clip.durationUs, "all of it")
        assertEquals("Welcome to the bay", saved().asset(clip.assetId)!!.displayName, "named by its first words")
        assertEquals(clip.id, saved().editorState.selectedClipId)
        assertNull(viewModel.uiState.value.work)
        assertNull(viewModel.uiState.value.tool, "the panel closes on the new clip")
        assertEquals(1, voiceMaker.releases, "and lets the voices go")

        viewModel.undo()
        assertTrue(soundLanes().isEmpty(), "one undo step")
    }

    @Test
    fun aSecondVoiceoverGoesOnALaneWithRoom() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        viewModel.addVoiceover("First words", "en-us-1", speed = 1f, pitch = 1f)
        viewModel.seekTo(2_000_000)

        viewModel.openTool(EditorTool.VOICEOVER)
        viewModel.addVoiceover("Second words", "en-us-1", speed = 1f, pitch = 1f)

        assertEquals(listOf(1, 1), soundLanes().map { it.clips.size }, "the first still plays there, so a second lane")
    }

    @Test
    fun previewSpeaksAndStops() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        voiceMaker.gate = CompletableDeferred()

        viewModel.previewVoiceover("Hello there", "en-us-1", speed = 1f, pitch = 1.5f)
        assertTrue(viewModel.uiState.value.voiceover!!.speaking)
        assertEquals(listOf(VoiceRequest("Hello there", "en-us-1", 1f, 1.5f)), voiceMaker.spoken)

        viewModel.stopVoiceover()

        assertEquals(1, voiceMaker.stops)
        assertFalse(viewModel.uiState.value.voiceover!!.speaking)
        assertTrue(soundLanes().isEmpty(), "a preview adds nothing")
    }

    @Test
    fun noVoiceOffersVoiceSettings() = runTest {
        voiceMaker.voiceList = VoiceList(engineName = null, voices = emptyList())
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.openTool(EditorTool.VOICEOVER)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoVoice), awaitItem())
        }

        assertNull(viewModel.uiState.value.tool, "nothing to speak with, so the panel does not stay")
        assertNull(viewModel.uiState.value.voiceover)
    }

    @Test
    fun textOverTheLimitCannotBeAdded() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)

        viewModel.addVoiceover("a".repeat(VoiceRequest.MAX_TEXT + 1), "en-us-1", speed = 1f, pitch = 1f)
        viewModel.addVoiceover("   ", "en-us-1", speed = 1f, pitch = 1f)
        viewModel.previewVoiceover("a".repeat(VoiceRequest.MAX_TEXT + 1), "en-us-1", speed = 1f, pitch = 1f)

        assertTrue(voiceMaker.spoken.isEmpty())
        assertTrue(soundLanes().isEmpty())
        assertEquals(EditorTool.VOICEOVER, viewModel.uiState.value.tool)
    }

    @Test
    fun aVoiceoverThatCouldNotBeMadeSaysWhy() = runTest {
        voiceMaker.voiceoverResult = VoiceResult.Failed(AiFailure.NO_SPACE)
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)

        viewModel.effects.test {
            viewModel.addVoiceover("Hello", "en-us-1", speed = 1f, pitch = 1f)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.NO_SPACE)), awaitItem())
        }

        assertTrue(soundLanes().isEmpty())
        assertEquals(EditorTool.VOICEOVER, viewModel.uiState.value.tool, "the words are still there to try again")
    }

    @Test
    fun theEngineIsReleasedWhenTheToolCloses() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        voiceMaker.gate = CompletableDeferred()
        viewModel.previewVoiceover("Hello", "en-us-1", speed = 1f, pitch = 1f)

        viewModel.openTool(null)

        assertEquals(1, voiceMaker.stops, "the preview stops")
        assertEquals(1, voiceMaker.releases)
        assertNull(viewModel.uiState.value.voiceover)
    }

    @Test
    fun leavingTheAppStopsThePreview() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        voiceMaker.gate = CompletableDeferred()
        viewModel.previewVoiceover("Hello", "en-us-1", speed = 1f, pitch = 1f)

        viewModel.onStop()

        assertEquals(1, voiceMaker.stops)
        assertFalse(viewModel.uiState.value.voiceover!!.speaking)
        assertEquals(EditorTool.VOICEOVER, viewModel.uiState.value.tool, "the panel stays, with its words")
    }

    @Test
    fun nothingIsHeardWhileAVoiceoverIsBeingMade() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        voiceMaker.voiceoverGate = CompletableDeferred()
        viewModel.addVoiceover("Hello", "en-us-1", speed = 1f, pitch = 1f)

        viewModel.previewVoiceover("Hi", "en-us-1", speed = 1f, pitch = 1f)

        assertEquals(listOf(VoiceRequest("Hello", "en-us-1", 1f, 1f)), voiceMaker.spoken, "only the one being made")
    }

    @Test
    fun theVoiceLastUsedIsOfferedAgain() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOICEOVER)
        viewModel.previewVoiceover("Hello", "ms-my-1", speed = 1f, pitch = 1f)
        viewModel.openTool(null)

        viewModel.openTool(EditorTool.VOICEOVER)

        assertEquals("ms-my-1", viewModel.uiState.value.voiceover!!.voiceId)
    }

    @Test
    fun voiceoverIsForVideoProjects() = runTest {
        val photo = MediaAsset("a1", "content://media/external/images/media/1", MediaKind.IMAGE, "IMG_1.jpg", width = 4000, height = 3000)
        repository.put(document(ProjectType.PHOTO).copy(assets = listOf(photo)))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.VOICEOVER)

        assertNull(viewModel.uiState.value.tool)
        assertNull(viewModel.uiState.value.voiceover)
    }
}
