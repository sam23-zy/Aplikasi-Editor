package com.frameflow.studio.feature.editor

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class RatioPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val clip = ClipUi(
        clip = Clip("c1", "a1", startUs = 0, sourceStartUs = 0, sourceEndUs = 5_000_000),
        asset = MediaAsset("a1", "content://media/external/video/media/1", MediaKind.VIDEO, "VID_1.mp4", durationUs = 5_000_000, width = 1920, height = 1080),
        offline = false,
    )

    @Test
    fun smartCropButtonRuns() {
        val state = EditorUiState(
            status = EditorStatus.READY,
            projectId = "p1",
            clips = listOf(clip),
            tool = EditorTool.RATIO,
            aspect = AspectRatio.Portrait9x16,
        )
        compose.setContent { FrameflowTheme { EditorTools(state = state, actions = RecordingActions(calls)) } }

        compose.onNodeWithText("9:16").assertIsSelected()
        compose.onNodeWithText("Smart crop").performClick()
        compose.onNodeWithText("16:9").performClick()

        assertEquals(listOf("smartCrop", "aspect:16:9"), calls, "Smart crop follows the faces in whichever ratio is chosen")
    }
}
