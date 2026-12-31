package com.frameflow.studio.feature.editor.photo

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ImageLayer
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
import com.frameflow.studio.feature.editor.LayerUi
import com.frameflow.studio.feature.editor.PhotoEditorUi
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.RecordingActions
import kotlin.math.cos
import kotlin.math.sin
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

    private val logo = MediaAsset(
        id = "a2",
        uri = "content://media/external/images/media/2",
        kind = MediaKind.IMAGE,
        displayName = "LOGO.png",
        width = 400,
        height = 400,
    )

    private val centred = ImageLayer(id = "l1", assetId = "a2", centerX = 0.5f, centerY = 0.5f, width = 0.4f)

    private fun ready(edit: PhotoEdit = PhotoEdit(), offline: Boolean = false, extra: List<MediaAsset> = emptyList()): EditorUiState {
        val document = ProjectDocument(
            id = "p1",
            name = "Portrait",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(asset) + extra,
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

    /** The Layers panel open on a photo with one centred layer, [selected] or not. */
    private fun withLayer(selected: String? = "l1"): EditorUiState {
        val base = ready(PhotoEdit(layers = listOf(centred)), extra = listOf(logo))
        return base.copy(
            tool = EditorTool.LAYERS,
            photoEditor = base.photoEditor!!.copy(selectedLayerId = selected, layers = listOf(LayerUi(centred, logo, offline = false))),
        )
    }

    private fun layerCommits() = calls.filter { it.startsWith("layer:") }

    private fun centerXOf(call: String) = Regex("centerX=([-0-9.]+)").find(call)!!.groupValues[1].toFloat()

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
    fun theToolRowLeavesOutToolsWhoseServiceClosed() {
        show(ready())

        compose.onNodeWithTag("tool_crop").assertExists()
        compose.onNodeWithTag("tool_retouch").assertExists()
        // Erase, Upscale and Enhance sent the photo to Stability AI, whose image API closed on 10 December 2026.
        for (tag in listOf("tool_erase", "tool_upscale", "tool_enhance")) compose.onNodeWithTag(tag).assertDoesNotExist()
    }

    @Test
    fun layersMode_dragMovesTheSelectedLayerLive_andCommitsOnceOnLift() {
        show(withLayer())
        compose.onNodeWithTag("layer_frame").assertExists()
        val drawn = preview.renders.size
        val canvas = compose.onNodeWithContentDescription("Project photo")

        canvas.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(10f, 0f)) }
        }
        compose.waitForIdle()

        val live = preview.renders.drop(drawn).mapNotNull { it.spec?.layers?.singleOrNull()?.layer?.centerX }
        assertTrue(live.any { it > 0.55f }, "the canvas shows the move while the finger is down: $live")
        assertTrue(layerCommits().isEmpty(), "nothing is committed yet: $calls")

        canvas.performTouchInput { up() }
        compose.waitForIdle()

        val commits = layerCommits()
        assertEquals(1, commits.size, "one step on lift: $calls")
        assertEquals(live.last(), centerXOf(commits.single()), 1e-4f)
        assertTrue(calls.none { it.startsWith("selectLayer:") }, "a drag is not a tap: $calls")
    }

    @Test
    fun layersMode_pinchSizesTheLayer() {
        show(withLayer())

        compose.onNodeWithContentDescription("Project photo").performTouchInput {
            pinch(center - Offset(40f, 0f), center - Offset(120f, 0f), center + Offset(40f, 0f), center + Offset(120f, 0f))
        }

        val commits = layerCommits()
        assertEquals(1, commits.size, "$calls")
        val width = Regex("width=([0-9.]+)").find(commits.single())!!.groupValues[1].toFloat()
        assertEquals(1.2f, width, 0.15f)
    }

    @Test
    fun layersMode_twistTurnsTheLayerClockwise() {
        show(withLayer())

        compose.onNodeWithContentDescription("Project photo").performTouchInput {
            fun at(degrees: Double, sign: Float): Offset {
                val radians = Math.toRadians(degrees)
                return center + Offset((cos(radians) * 60).toFloat(), (sin(radians) * 60).toFloat()) * sign
            }
            down(0, at(0.0, -1f))
            down(1, at(0.0, 1f))
            for (step in 1..18) {
                updatePointerTo(0, at(step * 5.0, -1f))
                updatePointerTo(1, at(step * 5.0, 1f))
                move()
            }
            up(0)
            up(1)
        }

        val commits = layerCommits()
        assertEquals(1, commits.size, "$calls")
        val turn = Regex("rotationDegrees=([-0-9.]+)").find(commits.single())!!.groupValues[1].toFloat()
        assertEquals(90f, turn, 3f)
    }

    @Test
    fun layersMode_tapPicksTheLayerUnderIt_orNone() {
        show(withLayer(selected = null))
        compose.onAllNodesWithTag("layer_frame").assertCountEquals(0)

        compose.onNodeWithContentDescription("Project photo").performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Project photo").performTouchInput { click(Offset(centerX, top + 2f)) }

        assertEquals(listOf("selectLayer:l1", "selectLayer:null"), calls)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun layersMode_talkBackMovesSizesAndTurnsTheSelectedLayer() {
        show(withLayer())
        val layer = compose.onNodeWithContentDescription("Layer LOGO.png")

        layer.performCustomAccessibilityActionWithLabel("Move right")
        layer.performCustomAccessibilityActionWithLabel("Make bigger")
        layer.performCustomAccessibilityActionWithLabel("Turn right")

        val commits = layerCommits()
        assertEquals(3, commits.size, "$calls")
        assertEquals(0.55f, centerXOf(commits[0]), 1e-4f)
        assertTrue("width=0.44" in commits[1], commits[1])
        assertTrue("rotationDegrees=15.0" in commits[2] && "width=0.44" in commits[2], "each step starts from the last: ${commits[2]}")
    }

    @Test
    fun layersMode_withNothingSelected_aDragMovesNoLayer() {
        show(withLayer(selected = null))

        compose.onNodeWithContentDescription("Project photo").performTouchInput { swipe(center, center + Offset(120f, 0f)) }

        assertTrue(layerCommits().isEmpty(), "$calls")
    }

    @Test
    fun outsideLayersMode_theLayerHasNoFrame_andStaysPut() {
        show(withLayer().copy(tool = null))
        compose.onAllNodesWithTag("layer_frame").assertCountEquals(0)

        compose.onNodeWithContentDescription("Project photo").performTouchInput { swipe(center, center + Offset(120f, 0f)) }
        compose.onNodeWithContentDescription("Project photo").performTouchInput { click(center) }

        assertTrue(calls.none { it.startsWith("layer:") || it.startsWith("selectLayer:") }, "$calls")
    }

    @Test
    fun layersPanel_opacityIsShownLive_andAddImageAsksForPictures() {
        show(withLayer())
        val drawn = preview.renders.size

        compose.onNodeWithTag("opacity_l1").performTouchInput { swipeLeft(startX = centerX, endX = left + width * 0.25f) }
        compose.onNodeWithText("Add image").performClick()

        val live = preview.renders.drop(drawn).mapNotNull { it.spec?.layers?.singleOrNull()?.layer?.opacity }
        assertTrue(live.any { it < 1f }, "the canvas showed the fade: $live")
        assertEquals(1, layerCommits().size, "$calls")
        assertEquals("addLayers", calls.last())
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
