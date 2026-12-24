package com.frameflow.studio.feature.editor.photo

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.testing.FakePhotoPreview
import com.frameflow.studio.feature.editor.EditorContent
import com.frameflow.studio.feature.editor.EditorStatus
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.LayerUi
import com.frameflow.studio.feature.editor.PhotoEditorUi
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.RecordingActions
import com.frameflow.studio.feature.editor.TextBox
import com.frameflow.studio.feature.editor.text.TextPanelUi
import com.frameflow.studio.feature.editor.text.TextTab
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Words on a photo in the editor's screen: the tool row, the Text panel and moving them on the canvas. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class PhotoTextCanvasTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val preview = FakePhotoPreview()
    private var current by mutableStateOf(EditorUiState())

    /** Landscape as stored, shown upright 3000 × 4000. */
    private val picture = MediaAsset(
        id = "a9",
        uri = "content://media/external/images/media/9",
        kind = MediaKind.IMAGE,
        displayName = "IMG_9.jpg",
        width = 4000,
        height = 3000,
        rotationDegrees = 90,
    )

    private val logo = MediaAsset(
        id = "a2",
        uri = "content://media/external/images/media/2",
        kind = MediaKind.IMAGE,
        displayName = "LOGO.png",
        width = 400,
        height = 400,
    )

    /** A square logo across 40% of the photo's width, in its middle. */
    private val centred = ImageLayer(id = "l1", assetId = "a2", width = 0.4f)

    private val hello = PhotoText("t1", "Hello")

    /** Below [hello], in the lower part of the photo and clear of the logo. */
    private val low = PhotoText("t2", "Low", placement = LayerPlacement(centerY = 0.85f))

    private fun state(tool: EditorTool?, texts: List<PhotoText> = listOf(hello, low), selectedTextId: String? = null): EditorUiState {
        val edit = PhotoEdit(layers = listOf(centred), texts = texts)
        val document = ProjectDocument(
            id = "p1",
            name = "Portrait",
            type = ProjectType.PHOTO,
            canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(picture, logo),
            photo = edit,
            createdAtMillis = 1,
            updatedAtMillis = 1,
        )
        val picked = texts.firstOrNull { it.id == selectedTextId }
        return EditorUiState(
            status = EditorStatus.READY,
            projectId = "p1",
            name = "Portrait",
            type = ProjectType.PHOTO,
            tool = tool,
            photo = PhotoUi(
                assetId = "a9",
                uri = picture.uri,
                displayName = "IMG_9.jpg",
                width = 3000,
                height = 4000,
                rotationDegrees = 90,
                sizeBytes = 0,
                dateTakenMillis = null,
                offline = false,
            ),
            textPanel = picked?.let { TextPanelUi(TextTab.EDIT, TextClip(it.id, 0, 1_000_000, it.text, it.style, it.placement), fonts = emptyList(), missingFont = false) },
            photoEditor = PhotoEditorUi(
                spec = PhotoSpec.of(document),
                edit = edit,
                selectedLayerId = null,
                layers = listOf(LayerUi(centred, logo, offline = false)),
                selectedTextId = selectedTextId,
                // A tenth of the photo high and 30% of it wide, as drawn at their own size.
                textBoxes = texts.associate { it.id to TextBox(width = 0.3f, height = 0.1f, scale = 1f) },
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

    /** The photo's height on the canvas node, which shows it whole and centred: [width] × [height] are the node's. */
    private fun frameHeight(width: Float, height: Float) = min(height, width * 4f / 3f)

    private fun textCommits() = calls.filter { it.startsWith("photoText:") }

    @Test
    fun photoToolRowHasTextEffectsAndBorder() {
        show(state(tool = null, texts = emptyList()))

        val tools = listOf("Crop", "Adjust", "Filters", "Layers", "Text", "Effects", "Border", "Info")
        for (tool in tools) compose.onNodeWithText(tool).performScrollTo().performClick()

        assertEquals(
            listOf("tool:CROP", "tool:ADJUST", "tool:FILTERS", "tool:LAYERS", "addPhotoText", "tool:EFFECTS", "tool:BORDER", "tool:INFO"),
            calls,
            "Text always adds one; a text is edited from the canvas or the Layers panel",
        )
    }

    @Test
    fun photoTextPanelHasNoAnimationTab() {
        show(state(tool = EditorTool.TEXT, selectedTextId = "t1"))

        for (tab in listOf("Edit", "Font", "Style")) compose.onNodeWithText(tab).assertExists()
        compose.onAllNodesWithText("Animation").assertCountEquals(0)
        compose.onAllNodesWithText("Split").assertCountEquals(0)

        compose.onNodeWithTag("text_words").performTextReplacement("Hello there")
        // The field hands its words on as the frame after the change is drawn.
        compose.waitForIdle()
        assertEquals("typePhotoText:t1:Hello there", calls.last())
        compose.onNodeWithText("Style").performClick()
        assertEquals("textTab:STYLE", calls.last())
    }

    @Test
    fun textMovesOnTheCanvasAboveLayers() {
        show(state(tool = EditorTool.LAYERS))
        val canvas = compose.onNodeWithContentDescription("Project photo")

        canvas.performTouchInput { click(center) }
        assertEquals(listOf("selectPhotoText:t1"), calls, "the text is above the logo")
        canvas.performTouchInput { click(center + Offset(0f, 0.12f * frameHeight(width.toFloat(), height.toFloat()))) }
        assertEquals("selectLayer:l1", calls.last(), "below the words the logo is picked")

        calls.clear()
        current = state(tool = EditorTool.LAYERS, selectedTextId = "t1")
        compose.waitForIdle()
        val drawn = preview.renders.size
        canvas.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(10f, 0f)) }
        }
        compose.waitForIdle()

        val live = preview.renders.drop(drawn).mapNotNull { render -> render.spec?.texts?.firstOrNull { it.id == "t1" }?.placement?.centerX }
        assertTrue(live.any { it > 0.55f }, "the canvas shows the move while the finger is down: $live")
        assertTrue(textCommits().isEmpty(), "nothing is committed yet: $calls")
        val layers = preview.renders.last().spec!!.layers.map { it.layer }
        assertEquals(listOf(centred), layers, "the logo stays put")

        canvas.performTouchInput { up() }
        compose.waitForIdle()

        val commits = textCommits()
        assertEquals(1, commits.size, "one step on lift: $calls")
        assertEquals(live.last(), Regex("centerX=([-0-9.]+)").find(commits.single())!!.groupValues[1].toFloat(), 1e-4f)
        assertTrue("text=Hello" in commits.single(), commits.single())
        assertTrue(calls.none { it.startsWith("layer:") || it.startsWith("select") }, "$calls")
    }

    @Test
    fun withTheTextPanelOpenTheCanvasPicksTextsOnly() {
        show(state(tool = EditorTool.TEXT, selectedTextId = "t1"))
        val canvas = compose.onNodeWithContentDescription("Project photo")

        canvas.performTouchInput { click(center + Offset(0f, 0.12f * frameHeight(width.toFloat(), height.toFloat()))) }
        assertEquals(emptyList(), calls, "a tap on the logo keeps the text being edited")

        canvas.performTouchInput { click(center + Offset(0f, 0.35f * frameHeight(width.toFloat(), height.toFloat()))) }
        assertEquals(listOf("selectPhotoText:t2"), calls, "another text is taken up in the panel")
    }

    @Test
    fun blankWordsAreLeftOffTheCanvasWhileTyped() {
        show(state(tool = EditorTool.TEXT, selectedTextId = "t1"))

        compose.onNodeWithTag("text_words").performTextReplacement("  ")
        compose.waitForIdle()

        val texts = preview.renders.last().spec!!.texts.map { it.id }
        assertEquals(listOf("t2"), texts, "nothing is left showing the old words")
    }
}
