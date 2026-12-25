package com.frameflow.studio.feature.editor.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimRange
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.EditorStatus
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorTools
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.LaneItemUi
import com.frameflow.studio.feature.editor.RecordingActions
import com.frameflow.studio.feature.editor.Selection
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class AudioPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(EditorUiState())

    private fun showTools(initial: EditorUiState) {
        state = initial
        compose.setContent {
            FrameflowTheme { EditorTools(state = state, actions = RecordingActions(calls)) }
        }
    }

    private var recording by mutableStateOf<RecordingUi?>(null)
    private var canReduceNoise by mutableStateOf(true)
    private var microphone by mutableStateOf(MicAccess.ALLOWED)

    private fun showRecordPanel() {
        compose.setContent {
            FrameflowTheme {
                RecordPanel(
                    recording = recording,
                    canReduceNoise = canReduceNoise,
                    microphone = microphone,
                    onRecord = { calls += "record:$it" },
                    onAllowMicrophone = { calls += "allowMicrophone" },
                    onOpenSettings = { calls += "settings" },
                    onStop = { calls += "stop" },
                    onCancel = { calls += "cancel" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    private val nothingSelected = EditorUiState(status = EditorStatus.READY, projectId = "p1", clips = listOf(video(1)), canSplit = true)

    private fun video(n: Int, sound: Boolean = true, volume: Float = 1f) = ClipUi(
        clip = Clip("c$n", "a$n", startUs = 0, sourceStartUs = 0, sourceEndUs = 10_000_000, volume = volume),
        asset = MediaAsset("a$n", "content://media/external/video/media/$n", MediaKind.VIDEO, "VID_$n.mp4", durationUs = 10_000_000, hasAudio = sound),
        offline = false,
    )

    private fun music(offline: Boolean = false) = LaneItemUi(
        id = "m1",
        trackId = "s1",
        startUs = 0,
        durationUs = 8_000_000,
        label = "Song",
        clip = Clip("m1", "s7", startUs = 0, sourceStartUs = 0, sourceEndUs = 8_000_000),
        asset = MediaAsset("s7", "content://media/external/audio/media/7", MediaKind.AUDIO, "Song.mp3", durationUs = 60_000_000, hasAudio = true),
        text = null,
        offline = offline,
        trim = TrimRange(0, 60_000_000),
    )

    private fun mainSelected(clip: ClipUi, tool: EditorTool? = null) =
        nothingSelected.copy(clips = listOf(clip), selectedClipId = clip.id, selection = Selection.MainClip(clip), tool = tool)

    private fun soundSelected(item: LaneItemUi, tool: EditorTool? = null) =
        nothingSelected.copy(selectedClipId = item.id, selection = Selection.LaneClip(item, TrackKind.AUDIO), tool = tool)

    /** The tools on show, in order, by the name in their `tool_<name>` tag. */
    private fun tools(): List<String> = compose
        .onAllNodes(SemanticsMatcher("has a tool tag") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tool_") == true })
        .fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.TestTag].removePrefix("tool_") }

    @Test
    fun audioMenuOffersFourSources() {
        showTools(nothingSelected)
        assertEquals(listOf("split", "add", "overlay", "audio", "text", "captions", "stickers", "shapes", "frames", "backgrounds", "ratio"), tools())
        compose.onNodeWithTag("tool_audio").performClick()

        state = nothingSelected.copy(tool = EditorTool.AUDIO)
        compose.onNodeWithText("Music").performClick()
        compose.onNodeWithText("Sounds").performClick()
        compose.onNodeWithText("Record").performClick()
        compose.onNodeWithText("Voiceover").performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("tool:AUDIO", "addMusic", "tool:SOUNDS", "tool:RECORD", "tool:VOICEOVER", "tool:null"), calls)
    }

    @Test
    fun theSoundsSheetListsEighteenSounds() {
        showTools(nothingSelected.copy(tool = EditorTool.SOUNDS))

        assertEquals(18, Sound.entries.size)
        for (sound in Sound.entries) compose.onNodeWithTag("sound_${sound.id}").performScrollTo().assertIsDisplayed()
        for (name in listOf("Glitch", "Heartbeat", "Typewriter", "Bass drop", "Notification", "Applause")) {
            compose.onNodeWithText(name).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun soundsPlayAndAdd() {
        showTools(nothingSelected.copy(tool = EditorTool.SOUNDS))
        // All of them, each with its own row.
        for (sound in Sound.entries) compose.onNodeWithTag("sound_${sound.id}").performScrollTo().assertIsDisplayed()

        compose.onNodeWithContentDescription("Play Whoosh").performScrollTo().performClick()
        state = state.copy(playingSound = Sound.WHOOSH)
        compose.onNodeWithContentDescription("Stop Whoosh").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Add Sparkle").performScrollTo().performClick()

        assertEquals(listOf("previewSound:WHOOSH", "previewSound:WHOOSH", "addSound:SPARKLE"), calls)
    }

    @Test
    fun recordPanelHidesNoiseSwitchWithoutSuppressor() {
        canReduceNoise = false
        showRecordPanel()
        compose.onNodeWithText("Reduce background noise").assertDoesNotExist()
        compose.onNodeWithContentDescription("Start recording").performClick()

        // Where the phone has one, it is on unless turned off.
        canReduceNoise = true
        compose.onNodeWithText("Reduce background noise").assertIsOn()
        compose.onNodeWithContentDescription("Start recording").performClick()
        compose.onNodeWithText("Reduce background noise").performClick()
        compose.onNodeWithText("Reduce background noise").assertIsOff()
        compose.onNodeWithContentDescription("Start recording").performClick()

        assertEquals(listOf("record:false", "record:true", "record:false"), calls)
    }

    @Test
    fun recordingShowsTimerAndStop() {
        recording = RecordingUi(elapsedUs = 65_000_000, level = 0.5f)
        showRecordPanel()

        compose.onNodeWithText("1:05").assertIsDisplayed()
        compose.onNodeWithContentDescription("Microphone level").assertIsDisplayed()
        // Only Stop and Cancel work while recording.
        compose.onNodeWithContentDescription("Start recording").assertDoesNotExist()
        compose.onNodeWithContentDescription("Done").assertDoesNotExist()
        compose.onNodeWithText("Reduce background noise").assertDoesNotExist()
        compose.onNodeWithText("Stop").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("stop", "cancel"), calls)
    }

    @Test
    fun refusedMicrophoneExplains() {
        microphone = MicAccess.REFUSED
        showRecordPanel()

        compose.onNodeWithText("FRAMEFLOW needs the microphone to record a voice-over.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Start recording").assertDoesNotExist()
        compose.onNodeWithText("Allow microphone").performClick()

        // Refused for good: only Settings can allow it now.
        microphone = MicAccess.BLOCKED
        compose.onNodeWithText("Allow microphone").assertDoesNotExist()
        compose.onNodeWithText("Open settings").performClick()

        assertEquals(listOf("allowMicrophone", "settings"), calls)
    }

    @Test
    fun volumePanelShowsFadesForAudio() {
        showTools(soundSelected(music(), tool = EditorTool.VOLUME))
        compose.onNodeWithText("Fade in").assertIsDisplayed()
        compose.onNodeWithText("Fade out").assertIsDisplayed()

        compose.onNodeWithContentDescription("Fade in").performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
        compose.onNodeWithContentDescription("Fade out").performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.onNodeWithContentDescription("Volume").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }

        // A video's own sound fades the same way.
        state = mainSelected(video(1), tool = EditorTool.VOLUME)
        compose.onNodeWithText("Fade in").assertIsDisplayed()

        assertEquals(listOf("fades:m1:1500000:0", "fades:m1:0:2000000", "volume:m1:0.5"), calls)
    }

    @Test
    fun extractAudioOnlyForVideoWithSound() {
        showTools(mainSelected(video(1)))
        assertEquals(listOf("split", "scenes", "speed", "volume", "extract_audio", "replace", "transform", "crop", "adjust", "filters", "effects", "freeze", "reverse", "duplicate", "delete"), tools())
        compose.onNodeWithTag("tool_extract_audio").performScrollTo().performClick()

        state = mainSelected(video(2, sound = false))
        assertEquals(listOf("split", "scenes", "speed", "replace", "transform", "crop", "adjust", "filters", "effects", "freeze", "reverse", "duplicate", "delete"), tools())
        // Its sound already off (extracted or muted): nothing to extract.
        state = mainSelected(video(3, volume = 0f))
        assertEquals(listOf("split", "scenes", "speed", "volume", "replace", "transform", "crop", "adjust", "filters", "effects", "freeze", "reverse", "duplicate", "delete"), tools())

        state = soundSelected(music())
        assertEquals(listOf("split", "volume", "speed", "duplicate", "delete"), tools())
        compose.onNodeWithTag("tool_volume").performClick()
        compose.onNodeWithTag("tool_duplicate").performClick()

        state = soundSelected(music(offline = true))
        assertEquals(listOf("relink", "delete"), tools())
        compose.onNodeWithTag("tool_relink").performClick()

        assertEquals(listOf("extractAudio:c1", "tool:VOLUME", "duplicate:m1", "relink:s7:AUDIO"), calls)
    }
}
