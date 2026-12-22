package com.frameflow.studio.feature.editor.photo

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.testing.FakePhotoPreview
import com.frameflow.studio.feature.editor.EditorContent
import com.frameflow.studio.feature.editor.EditorStatus
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.PhotoEditorUi
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.RecordingActions
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class PhotoEditorTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val preview = FakePhotoPreview()
    private var current by mutableStateOf(EditorUiState())

    private val asset = MediaAsset(
        id = "a9",
        uri = "content://media/external/images/media/9",
        kind = MediaKind.IMAGE,
        displayName = "IMG_9.jpg",
        width = 4000,
        height = 3000,
        rotationDegrees = 90,
        sizeBytes = 2_500_000,
    )

    private val photo = PhotoUi(
        assetId = "a9",
        uri = asset.uri,
        displayName = "IMG_9.jpg",
        width = 3000,
        height = 4000,
        rotationDegrees = 90,
        sizeBytes = 2_500_000,
        dateTakenMillis = null,
        offline = false,
    )

    private fun ready(edit: PhotoEdit = PhotoEdit(), offline: Boolean = false): EditorUiState {
        val document = ProjectDocument(
            id = "p1",
            name = "Portrait",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(asset),
            photo = edit,
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        return EditorUiState(
            status = EditorStatus.READY,
            projectId = "p1",
            name = "Portrait",
            type = ProjectType.PHOTO,
            photo = photo.copy(offline = offline),
            offlineAssetIds = if (offline) setOf("a9") else emptySet(),
            photoEditor = PhotoEditorUi(
                spec = if (offline) null else PhotoSpec.of(document),
                edit = edit,
                selectedLayerId = null,
                layers = emptyList(),
            ),
        )
    }

    private fun show(state: EditorUiState) {
        current = state
        compose.setContent {
            FrameflowTheme {
                EditorContent(
                    state = current,
                    player = null,
                    snackbar = remember { SnackbarHostState() },
                    actions = remember { RecordingActions(calls) },
                    photoPreview = preview,
                )
            }
        }
    }

    @Test
    fun photoToolsAreCropAdjustAndInfo() {
        show(ready())

        compose.onNodeWithText("Crop").assertIsDisplayed()
        compose.onNodeWithText("Adjust").assertIsDisplayed()
        compose.onNodeWithText("Info").assertIsDisplayed()
        // Filters and Layers arrive with their panels; until then they are not shown at all.
        for (later in listOf("Filters", "Layers")) compose.onAllNodesWithText(later).assertCountEquals(0)
        compose.onNodeWithText("Crop").performClick()
        compose.onNodeWithText("Adjust").performClick()
        compose.onNodeWithText("Info").performClick()

        assertEquals(listOf("tool:CROP", "tool:ADJUST", "tool:INFO"), calls)
    }

    @Test
    fun adjustPreviewsLiveOnTheCanvas_andCommitsOnRelease() {
        show(ready().copy(tool = EditorTool.ADJUST))
        compose.onNodeWithText("Contrast").performClick()
        val drawn = preview.renders.size

        compose.onNodeWithContentDescription("Contrast").performTouchInput { swipeRight(startX = centerX, endX = right) }

        val live = preview.renders.drop(drawn).mapNotNull { it.spec?.grade?.adjustments?.contrast }
        assertTrue(live.any { it > 0f }, "the canvas showed the drag: $live")
        val committed = calls.filter { it.startsWith("photoGrade:") }
        assertEquals(1, committed.size, "one step on release: $calls")
    }

    @Test
    fun cropDoneAppliesTheTransform() {
        show(ready().copy(tool = EditorTool.CROP))

        compose.onNodeWithText("Rotate").performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("photoTransform:${ClipTransform(rotationDegrees = 90)}", "tool:null"), calls)
    }

    @Test
    fun cropOpensOnTheCurrentTransform_andDoneWithoutAChangeAppliesNothing() {
        show(ready(PhotoEdit(transform = ClipTransform(rotationDegrees = 180))).copy(tool = EditorTool.CROP))

        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("tool:null"), calls)
    }

    @Test
    fun compareHoldShowsOriginalLabel() {
        show(ready())
        compose.onAllNodesWithText("Original").assertCountEquals(0)
        assertTrue(preview.renders.isNotEmpty() && preview.renders.none { it.before }, "the edited photo is drawn")

        compose.onNodeWithContentDescription("Compare").performTouchInput { down(center) }
        compose.onNodeWithText("Original").assertIsDisplayed()
        assertTrue(preview.renders.last().before, "the original is drawn while held")

        compose.onNodeWithContentDescription("Compare").performTouchInput { up() }
        compose.onAllNodesWithText("Original").assertCountEquals(0)
        assertTrue(!preview.renders.last().before)

        // TalkBack has no hold: its double tap turns the original on, and again off.
        compose.onNodeWithContentDescription("Compare").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Original").assertIsDisplayed()
        compose.onNodeWithContentDescription("Compare").performSemanticsAction(SemanticsActions.OnClick)
        compose.onAllNodesWithText("Original").assertCountEquals(0)
    }

    @Test
    fun undoRedoShownForPhotoProjects() {
        show(ready().copy(canUndo = true, canRedo = false))

        compose.onNodeWithContentDescription("Redo").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Undo").performClick()

        assertEquals(listOf("undo"), calls)
    }

    @Test
    fun infoShowsTheDetails() {
        show(ready().copy(tool = EditorTool.INFO))

        compose.onNodeWithText("IMG_9.jpg").assertIsDisplayed()
        compose.onNodeWithText("3000 × 4000").assertIsDisplayed()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("tool:null"), calls)
    }

    @Test
    fun offlinePhotoOffersRelink() {
        show(ready(offline = true))

        compose.onNodeWithText("Photo unavailable").assertIsDisplayed()
        compose.onAllNodesWithText("Crop").assertCountEquals(0)
        compose.onNodeWithText("Relink").performClick()

        assertEquals(listOf("relink:a9:IMAGE"), calls)
    }
}
