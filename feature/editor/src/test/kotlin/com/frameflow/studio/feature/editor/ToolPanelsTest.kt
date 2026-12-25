package com.frameflow.studio.feature.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MaskShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ReverseSource
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimRange
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class ToolPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(EditorUiState())

    private fun show(initial: EditorUiState) {
        state = initial
        compose.setContent {
            FrameflowTheme { EditorTools(state = state, actions = RecordingActions(calls)) }
        }
    }

    private fun video(n: Int, seconds: Int, sound: Boolean = true, offline: Boolean = false, speed: Float = 1f, volume: Float = 1f) =
        ClipUi(
            clip = Clip("c$n", "a$n", startUs = 0, sourceStartUs = 0, sourceEndUs = seconds * 1_000_000L, speed = speed, volume = volume),
            asset = MediaAsset(
                id = "a$n",
                uri = "content://media/external/video/media/$n",
                kind = MediaKind.VIDEO,
                displayName = "VID_$n.mp4",
                durationUs = seconds * 1_000_000L,
                width = 1440,
                height = 1080,
                hasAudio = sound,
            ),
            offline = offline,
        )

    private fun photo(n: Int, durationUs: Long) = ClipUi(
        clip = Clip("c$n", "a$n", startUs = 0, sourceStartUs = 0, sourceEndUs = durationUs),
        asset = MediaAsset("a$n", "content://media/external/images/media/$n", MediaKind.IMAGE, "IMG_$n.jpg", width = 3000, height = 4000),
        offline = false,
    )

    private fun editing(clip: ClipUi, tool: EditorTool? = null) = EditorUiState(
        status = EditorStatus.READY,
        projectId = "p1",
        clips = listOf(clip),
        selectedClipId = clip.id,
        selection = Selection.MainClip(clip),
        tool = tool,
        canSplit = true,
    )

    /** Photo o1 on an overlay lane, selected, with its [key] and [mask]. */
    private fun overlaySelected(key: ChromaKey?, mask: LayerMask? = null, tool: EditorTool? = null): EditorUiState {
        val asset = MediaAsset("a9", "content://media/external/images/media/9", MediaKind.IMAGE, "IMG_9.jpg", width = 1600, height = 900)
        val clip = Clip("o1", asset.id, startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = 3_000_000, chromaKey = key, mask = mask)
        val item = LaneItemUi("o1", "v1", clip.startUs, clip.durationUs, "IMG_9", clip, asset, text = null, offline = false, trim = TrimRange(0, 3_000_000))
        return nothingSelected.copy(selectedClipId = "o1", selection = Selection.LaneClip(item, TrackKind.OVERLAY), tool = tool, playheadUs = 2_000_000)
    }

    private val nothingSelected = EditorUiState(status = EditorStatus.READY, projectId = "p1", clips = listOf(video(1, 10)), canSplit = true)

    /** The tools on show, in order, by the name in their `tool_<name>` tag. */
    private fun tools(): List<String> = compose
        .onAllNodes(SemanticsMatcher("has a tool tag") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tool_") == true })
        .fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.TestTag].removePrefix("tool_") }

    @Test
    fun toolsMatchTheSelectedClip() {
        show(editing(video(1, 10)))
        assertEquals(listOf("split", "scenes", "speed", "volume", "extract_audio", "replace", "transform", "crop", "adjust", "filters", "effects", "freeze", "reverse", "duplicate", "delete"), tools())

        state = editing(photo(2, 3_000_000))
        assertEquals(listOf("split", "duration", "replace", "transform", "crop", "adjust", "filters", "effects", "duplicate", "delete"), tools())

        state = editing(video(3, 10, sound = false))
        assertEquals(listOf("split", "scenes", "speed", "replace", "transform", "crop", "adjust", "filters", "effects", "freeze", "reverse", "duplicate", "delete"), tools())

        state = editing(video(4, 10, offline = true))
        assertEquals(listOf("relink", "delete"), tools())

        state = nothingSelected
        assertEquals(listOf("split", "add", "overlay", "audio", "text", "captions", "stickers", "shapes", "frames", "backgrounds", "ratio"), tools())
    }

    @Test
    fun aSelectedTextHasTextTools() {
        val title = TextClip("t1", 0, 3_000_000, "Hello")
        val item = LaneItemUi("t1", "x1", 0, 3_000_000, "Hello", clip = null, asset = null, text = title, offline = false, trim = TrimRange(0, 3_000_000))
        show(nothingSelected.copy(selectedClipId = "t1", selection = Selection.Text(item)))
        assertEquals(listOf("text_edit", "font", "style", "animation", "split", "duplicate", "delete"), tools())

        for (tool in listOf("text_edit", "font", "style", "animation", "duplicate", "delete")) {
            compose.onNodeWithTag("tool_$tool").performScrollTo().performClick()
        }

        assertEquals(
            listOf(
                "tool:TEXT", "textTab:EDIT", "tool:TEXT", "textTab:FONT", "tool:TEXT", "textTab:STYLE", "tool:TEXT", "textTab:ANIMATION",
                "duplicate:t1", "remove:t1",
            ),
            calls,
        )
    }

    @Test
    fun aSelectedCueHasCaptionTools() {
        val cue = TextClip("q1", 0, 2_000_000, "Hello")
        val item = LaneItemUi("q1", "k1", 0, 2_000_000, "Hello", clip = null, asset = null, text = cue, offline = false, trim = TrimRange(0, 2_000_000))
        show(nothingSelected.copy(selectedClipId = "q1", selection = Selection.Caption(item)))
        assertEquals(listOf("captions", "delete"), tools())

        compose.onNodeWithTag("tool_captions").performClick()
        compose.onNodeWithTag("tool_delete").performClick()

        assertEquals(listOf("tool:CAPTIONS", "remove:q1"), calls)
    }

    @Test
    fun captionsOpensItsPanel() {
        show(nothingSelected)

        compose.onNodeWithTag("tool_captions").performScrollTo().performClick()

        assertEquals(listOf("tool:CAPTIONS"), calls)
    }

    @Test
    fun textAddsATitle() {
        show(nothingSelected)

        compose.onNodeWithTag("tool_text").performScrollTo().performClick()

        assertEquals(listOf("addText"), calls)
    }

    @Test
    fun clipAdjustCommitsOnRelease() {
        show(editing(video(1, 10), tool = EditorTool.ADJUST))
        compose.onNodeWithText("Contrast").performScrollTo().performClick()

        compose.onNodeWithContentDescription("Contrast").performTouchInput { swipeRight(startX = centerX, endX = right) }

        // The preview is rebuilt once, on release, not for every step of the drag.
        assertEquals(1, calls.count { it.startsWith("clipGrade:c1:") }, "$calls")
        compose.onNodeWithContentDescription("Done").performClick()
        assertEquals("tool:null", calls.last())
    }

    @Test
    fun clipFiltersCommitToTheClip() {
        show(editing(video(1, 10), tool = EditorTool.FILTERS))
        compose.onNodeWithText("Vivid").performClick()

        val commit = calls.single { it.startsWith("clipGrade:c1:") }
        assertTrue("builtin:vivid" in commit, commit)
        compose.onNodeWithText("Import LUT").performClick()
        assertEquals("importLut", calls.last())
    }

    @Test
    fun theToolsDoWhatTheySay() {
        show(editing(video(1, 10)).copy(canFreeze = true, canReverse = true))
        // More tools than fit across scroll sideways.
        for (tool in listOf("split", "scenes", "speed", "volume", "extract_audio", "replace", "transform", "crop", "adjust", "filters", "effects", "freeze", "reverse", "duplicate", "delete")) {
            compose.onNodeWithTag("tool_$tool").performScrollTo().performClick()
        }

        state = editing(video(4, 10, offline = true))
        compose.onNodeWithTag("tool_relink").performClick()

        state = nothingSelected
        compose.onNodeWithTag("tool_add").performClick()
        compose.onNodeWithTag("tool_overlay").performScrollTo().performClick()
        compose.onNodeWithTag("tool_ratio").performScrollTo().performClick()

        assertEquals(
            listOf(
                "split", "findScenes", "tool:SPEED", "tool:VOLUME", "extractAudio:c1", "replace", "tool:TRANSFORM", "tool:CROP", "tool:ADJUST", "tool:FILTERS", "tool:EFFECTS", "freeze", "reverse",
                "duplicate:c1", "remove:c1",
                "relink:a4:VIDEO", "add", "addOverlay", "tool:RATIO",
            ),
            calls,
        )
    }

    @Test
    fun freezeAndReverseWaitUntilTheyCanAct() {
        show(editing(video(1, 10)))

        compose.onNodeWithTag("tool_freeze").performScrollTo().assertIsNotEnabled().performClick()
        compose.onNodeWithTag("tool_reverse").performScrollTo().assertIsNotEnabled().performClick()

        assertEquals(emptyList(), calls)
    }

    @Test
    fun aReversedClipShowsReverseOn() {
        val reversed = video(1, 10).let { it.copy(clip = it.clip.copy(reversedFrom = ReverseSource("a0", 0, 10_000_000))) }
        show(editing(reversed).copy(canReverse = true))

        compose.onNodeWithTag("tool_reverse").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On"))
            .performClick()
        compose.onNodeWithTag("tool_freeze").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))

        assertEquals(listOf("reverse"), calls, "the view model restores it")
    }

    @Test
    fun transformPanelShowsTheClipsPlacementAndResetsIt() {
        val clip = video(1, 10).let { it.copy(clip = it.clip.copy(placement = LayerPlacement(scale = 1.5f, rotationDegrees = 10f))) }
        show(editing(clip, tool = EditorTool.TRANSFORM).copy(playheadUs = 2_000_000))

        compose.onNodeWithText("150%").assertExists()
        compose.onNodeWithText("10°").assertExists()
        compose.onNodeWithText("Reset").performClick()

        assertEquals(listOf("setPlacement:c1:${LayerPlacement()}"), calls)
    }

    @Test
    fun overlayRowOffersChromaKeyAndMaskAfterOpacity() {
        show(overlaySelected(ChromaKey()))

        assertEquals(
            listOf("split", "opacity", "chroma_key", "mask", "cut_out", "crop", "adjust", "filters", "effects", "duplicate", "delete"),
            tools(),
        )
        compose.onNodeWithTag("tool_chroma_key").performClick()
        compose.onNodeWithTag("tool_mask").performClick()
        compose.onNodeWithTag("tool_cut_out").performClick()

        assertEquals(listOf("tool:CHROMA_KEY", "tool:MASK", "cutOutOverlay:o1"), calls, "Cut out starts at once, with no panel")
    }

    @Test
    fun chromaKeyPanelKeysTheOverlayAndTakesTheEyedropperOut() {
        show(overlaySelected(ChromaKey(strength = 0.6f), tool = EditorTool.CHROMA_KEY))

        compose.onNodeWithText("Pick colour").performClick()
        compose.onNodeWithText("Remove a colour").performClick()

        assertEquals(listOf("pickKeyColour:true", "chromaKey:o1:null"), calls)
    }

    @Test
    fun whilePickingTheChromaKeyPanelSaysWhatToTap() {
        show(overlaySelected(ChromaKey(), tool = EditorTool.CHROMA_KEY).copy(pickingKeyColour = true))

        compose.onNodeWithText("Tap the overlay to pick its colour").assertExists()
        compose.onNodeWithText("Pick colour").performClick()

        assertEquals(listOf("pickKeyColour:false"), calls)
    }

    @Test
    fun maskPanelSetsTheOverlaysMask() {
        show(overlaySelected(key = null, mask = LayerMask(MaskShape.LINEAR, centerX = 0.2f), tool = EditorTool.MASK))

        compose.onNodeWithText("Circle").performClick()

        assertEquals(listOf("mask:o1:${LayerMask(MaskShape.CIRCLE, centerX = 0.2f)}"), calls)
    }

    @Test
    fun effectsPanelSetsTheClipsEffects() {
        show(editing(video(1, 10), tool = EditorTool.EFFECTS))

        compose.onNodeWithTag("effect_GLOW").performScrollTo().performClick()

        assertEquals(listOf("effects:c1:${listOf(EffectChoice(EffectKind.GLOW))}"), calls)
    }

    @Test
    fun effectsPanelSaysWhenThreeAreOn() {
        val three = listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.GLOW), EffectChoice(EffectKind.FILM))
        show(editing(video(1, 10).let { it.copy(clip = it.clip.copy(effects = three)) }, tool = EditorTool.EFFECTS))

        compose.onNodeWithTag("effect_WAVE").performScrollTo().performClick()

        assertEquals(listOf("effectsFull"), calls)
    }

    @Test
    fun splitWaitsForAPlayheadInsideAClip() {
        show(editing(video(1, 10)).copy(canSplit = false))

        compose.onNodeWithTag("tool_split").assertIsNotEnabled().performClick()

        assertEquals(emptyList(), calls)
    }

    @Test
    fun speedPresetsAndReset() {
        show(editing(video(1, 10), tool = EditorTool.SPEED))
        compose.onNodeWithText("Length 10.0 s").assertIsDisplayed()
        compose.onNodeWithText("Reset").assertIsNotEnabled()

        compose.onNodeWithText("2×").performClick()
        state = editing(video(1, 10, speed = 2f), tool = EditorTool.SPEED)
        compose.onNodeWithText("Length 5.0 s").assertIsDisplayed()
        compose.onNodeWithText("Reset").performClick()

        assertEquals(listOf("speed:c1:2.0", "speed:c1:1.0"), calls)
    }

    @Test
    fun theSpeedSliderCommitsWhenReleased_andShowsTheNewLength() {
        show(editing(video(1, 10), tool = EditorTool.SPEED))

        // The slider is logarithmic: 1× sits in the middle, 2× three quarters along.
        compose.onNodeWithContentDescription("Speed").performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }

        assertEquals(listOf("speed:c1:2.0"), calls)
        compose.onNodeWithText("Length 5.0 s").assertIsDisplayed()
    }

    @Test
    fun volumeMuteAndReset() {
        show(editing(video(1, 10, volume = 1.5f), tool = EditorTool.VOLUME))
        compose.onNodeWithText("150%").assertIsDisplayed()

        compose.onNodeWithText("Mute").performClick()
        state = editing(video(1, 10, volume = 0f), tool = EditorTool.VOLUME)
        compose.onNodeWithText("Unmute").performClick()
        compose.onNodeWithText("Reset").performClick()
        compose.onNodeWithContentDescription("Volume").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }

        assertEquals(listOf("volume:c1:0.0", "volume:c1:1.0", "volume:c1:1.0", "volume:c1:0.5"), calls)
    }

    @Test
    fun durationResetUsesTheSettingsDefault() {
        show(editing(photo(2, 7_500_000), tool = EditorTool.DURATION).copy(defaultPhotoDurationUs = 4_000_000))
        compose.onNodeWithText("7.5 s").assertIsDisplayed()

        compose.onNodeWithText("Reset").performClick()
        // Also logarithmic, from 0.5 s to 30 s: the middle is √60 × 0.5 s ≈ 3.9 s.
        compose.onNodeWithContentDescription("Duration").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }

        assertEquals(listOf("duration:c2:4000000", "duration:c2:3900000"), calls)
    }

    @Test
    fun ratioSetsTheProjectAspect() {
        show(nothingSelected.copy(tool = EditorTool.RATIO, aspect = AspectRatio.Portrait9x16))
        compose.onNodeWithText("9:16").assertIsSelected()

        compose.onNodeWithText("16:9").performClick()
        // Original is the first clip's own shape: 1440 × 1080 is 4:3.
        compose.onNodeWithText("Original").performClick()

        assertEquals(listOf("aspect:16:9", "aspect:4:3"), calls)
    }

    @Test
    fun donePutsTheToolsBack() {
        show(editing(video(1, 10), tool = EditorTool.VOLUME))

        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("tool:null"), calls)
    }
}
