package com.frameflow.studio.feature.editor

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectType
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The editor menu's Save as template and its dialog. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class SaveTemplateDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var current by mutableStateOf(EditorUiState())

    private fun show(state: EditorUiState) {
        current = state
        compose.setContent {
            FrameflowTheme {
                EditorContent(
                    state = current,
                    player = null,
                    snackbar = remember { SnackbarHostState() },
                    actions = remember { RecordingActions(calls) },
                )
            }
        }
    }

    private fun clip(n: Int, uri: String = "content://media/external/video/media/$n", kind: MediaKind = MediaKind.VIDEO) = ClipUi(
        clip = Clip("c$n", "a$n", startUs = (n - 1) * 3_000_000L, sourceStartUs = 0, sourceEndUs = 3_000_000),
        asset = MediaAsset(id = "a$n", uri = uri, kind = kind, displayName = "VID_$n.mp4", durationUs = 3_000_000),
        offline = false,
    )

    private val ready = EditorUiState(
        status = EditorStatus.READY,
        projectId = "p1",
        name = "Trip",
        clips = listOf(clip(1), clip(2)),
        preview = PreviewState(durationUs = 6_000_000, ready = true),
        durationUs = 6_000_000,
    )

    private val note =
        "The template keeps the timing, transitions, looks, texts, stickers, sounds and the app's music. " +
            "Your own photos, videos and music are not kept: each clip becomes a slot to fill."

    @Test
    fun theDialogSaysWhatIsNotKept() {
        show(ready.copy(saveTemplate = SaveTemplateDialog(name = "Trip", tooMany = false)))

        compose.onNodeWithText("Save as template").assertIsDisplayed()
        compose.onNodeWithText(note).assertIsDisplayed()
        compose.onNodeWithText("Only the first 16 clips become slots.").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("Trip")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Name").assertIsDisplayed()

        compose.onNode(hasSetTextAction()).performTextReplacement("  Road trip ")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("saveTemplate:Road trip", "dismissSaveTemplate"), calls)
    }

    @Test
    fun theDialogWarnsAboutClipsPastSixteen() {
        show(ready.copy(saveTemplate = SaveTemplateDialog(name = "Trip", tooMany = true)))

        compose.onNodeWithText(note, substring = true).assertIsDisplayed()
        compose.onNodeWithText("Only the first 16 clips become slots.", substring = true).assertIsDisplayed()
    }

    @Test
    fun aBlankNameCannotBeSaved() {
        show(ready.copy(saveTemplate = SaveTemplateDialog(name = "Trip", tooMany = false)))

        compose.onNode(hasSetTextAction()).performTextReplacement("   ")
        compose.onNodeWithText("Save").performClick()

        assertEquals(emptyList(), calls)
    }

    @Test
    fun theMenuOffersSaveAsTemplateOnlyWithAClip() {
        // Only a card of the app's own: nothing for a slot to be made of.
        show(ready.copy(clips = listOf(clip(1, uri = OwnedMedia.backgroundUri("ink", 1080, 1920), kind = MediaKind.IMAGE))))
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Version history").assertIsDisplayed()
        compose.onNodeWithText("Save as template").assertDoesNotExist()

        current = ready.copy(clips = emptyList())
        compose.onNodeWithText("Version history").assertIsDisplayed()
        compose.onNodeWithText("Save as template").assertDoesNotExist()

        current = ready
        compose.onNodeWithText("Save as template").performClick()

        assertEquals(listOf("openSaveTemplate"), calls)
        assertFalse(ready.copy(type = ProjectType.PHOTO).canSaveAsTemplate, "a photo project has no timeline to make slots of")
    }
}
