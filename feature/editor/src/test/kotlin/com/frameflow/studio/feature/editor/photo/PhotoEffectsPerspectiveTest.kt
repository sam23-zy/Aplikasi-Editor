package com.frameflow.studio.feature.editor.photo

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.testing.FakePhotoPreview
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.EditorContent
import com.frameflow.studio.feature.editor.EditorStatus
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.PhotoEditorUi
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.RecordingActions
import com.frameflow.studio.feature.editor.crop.CropEditor
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The photo's Effects panel, and the perspective in its Crop tool. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class PhotoEffectsPerspectiveTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var current by mutableStateOf(EditorUiState())

    /** A video clip's crop, shown in place of the editor when set: the activity takes its content once. */
    private var videoCrop by mutableStateOf<ClipUi?>(null)

    private val picture = MediaAsset(
        id = "a9",
        uri = "content://media/external/images/media/9",
        kind = MediaKind.IMAGE,
        displayName = "IMG_9.jpg",
        width = 4000,
        height = 3000,
    )

    private fun state(tool: EditorTool, edit: PhotoEdit = PhotoEdit()): EditorUiState {
        val document = ProjectDocument(
            id = "p1",
            name = "Landscape",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(picture),
            photo = edit,
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        return EditorUiState(
            status = EditorStatus.READY,
            projectId = "p1",
            name = "Landscape",
            type = ProjectType.PHOTO,
            tool = tool,
            photo = PhotoUi(
                assetId = "a9",
                uri = picture.uri,
                displayName = "IMG_9.jpg",
                width = 4000,
                height = 3000,
                rotationDegrees = 0,
                sizeBytes = 0,
                dateTakenMillis = null,
                offline = false,
            ),
            photoEditor = PhotoEditorUi(spec = PhotoSpec.of(document), edit = edit, selectedLayerId = null, layers = emptyList()),
        )
    }

    private fun show(state: EditorUiState) {
        current = state
        compose.setContent {
            FrameflowTheme {
                val clip = videoCrop
                if (clip != null) {
                    CropEditor(clip = clip, playheadUs = 0, onApply = {}, onClose = {}, modifier = Modifier.fillMaxSize())
                } else {
                    EditorContent(
                        state = current,
                        player = null,
                        snackbar = remember { SnackbarHostState() },
                        actions = remember { RecordingActions(calls) },
                        photoPreview = remember { FakePhotoPreview() },
                    )
                }
            }
        }
    }

    private fun perspectiveCommits() = calls.filter { it.startsWith("photoPerspective:") }

    @Test
    fun photoEffectsPanelShowsSevenKinds() {
        show(state(EditorTool.EFFECTS))

        for (kind in EffectKind.entries) {
            compose.onAllNodesWithTag("effect_${kind.name}", useUnmergedTree = true).assertCountEquals(if (kind.forPhotos) 1 else 0)
        }
        compose.onNodeWithTag("effect_BLUR").performScrollTo().performClick()

        assertEquals(listOf("photoEffects:[EffectChoice(kind=BLUR, intensity=0.5)]"), calls)
    }

    @Test
    fun photoEffectsPanelSaysThePhotosLimit() {
        show(state(EditorTool.EFFECTS))

        compose.onNodeWithText("Up to 3 effects on a photo").assertExists()
        compose.onAllNodesWithText("Up to 3 effects on a clip").assertCountEquals(0)
    }

    @Test
    fun perspectiveSlidersShowInPhotoCropOnly() {
        show(state(EditorTool.CROP))
        compose.onNodeWithText("Perspective").assertExists()
        compose.onNodeWithContentDescription("Vertical").assertExists()
        compose.onNodeWithContentDescription("Horizontal").assertExists()

        videoCrop = video()
        compose.waitForIdle()
        compose.onNodeWithTag("crop_stage").assertExists()
        compose.onAllNodesWithText("Perspective").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Vertical").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Horizontal").assertCountEquals(0)
    }

    @Test
    fun releaseCommitsThePerspective() {
        show(state(EditorTool.CROP))
        val vertical = compose.onNodeWithContentDescription("Vertical")

        vertical.performScrollTo().performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(width * 0.05f, 0f)) }
        }
        compose.waitForIdle()
        assertTrue(perspectiveCommits().isEmpty(), "nothing is committed while dragging: $calls")
        // A quarter of the way across a slider that runs from −100 to 100.
        val shown = vertical.fetchSemanticsNode().config[SemanticsProperties.StateDescription].toInt()
        assertTrue(shown in 20..60, "the slider shows how far it went: $shown")
        compose.onNodeWithText("$shown").assertExists()

        vertical.performTouchInput { up() }
        val commit = perspectiveCommits().single()
        assertTrue("vertical=${shown / 100f}," in commit && "horizontal=0.0" in commit, "what was shown is what is kept: $commit")

        compose.onNodeWithContentDescription("Horizontal").performSemanticsAction(SemanticsActions.SetProgress) { it(-0.5f) }
        assertTrue("horizontal=-0.5" in perspectiveCommits().last(), "${perspectiveCommits()}")
        assertTrue(calls.none { it.startsWith("photoTransform:") }, "the crop is still left for Done: $calls")
    }

    @Test
    fun resetAlsoStraightensThePerspective() {
        show(state(EditorTool.CROP, PhotoEdit(perspective = Perspective(vertical = 0.4f))))
        compose.onNodeWithText("40").assertExists()

        compose.onNodeWithText("Reset").performClick()

        assertEquals(listOf("photoPerspective:${Perspective()}"), perspectiveCommits())
    }

    private fun video() = ClipUi(
        clip = Clip("c1", "a1", startUs = 0, sourceStartUs = 0, sourceEndUs = 10_000_000),
        asset = MediaAsset(
            id = "a1",
            uri = "content://media/external/video/media/1",
            kind = MediaKind.VIDEO,
            displayName = "VID_1.mp4",
            durationUs = 10_000_000,
            width = 1920,
            height = 1080,
            hasAudio = true,
        ),
        offline = false,
    )
}
