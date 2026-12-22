package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.LayerUi
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class LayersPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val previews = mutableListOf<ImageLayer?>()
    private var selected by mutableStateOf<String?>(null)

    private fun asset(n: Int) = MediaAsset(
        id = "a$n",
        uri = "content://media/external/images/media/$n",
        kind = MediaKind.IMAGE,
        displayName = "IMG_$n.jpg",
        width = 400,
        height = 300,
    )

    private fun layerUi(id: String, n: Int, opacity: Float = 1f, offline: Boolean = false) =
        LayerUi(ImageLayer(id = id, assetId = "a$n", opacity = opacity), asset(n), offline)

    /** Bottom to top. */
    private val three = listOf(layerUi("l1", 1), layerUi("l2", 2), layerUi("l3", 3))

    private fun show(layers: List<LayerUi> = three, selectedId: String? = null) {
        selected = selectedId
        compose.setContent {
            FrameflowTheme {
                LayersPanel(
                    layers = layers,
                    selectedId = selected,
                    onSelect = { calls += "select:$it" },
                    onUpdate = { calls += "update:${it.id}:${it.opacity}" },
                    onMove = { id, to -> calls += "move:$id:$to" },
                    onRemove = { calls += "remove:$it" },
                    onAdd = { calls += "add" },
                    onRelink = { calls += "relink:$it" },
                    onClose = { calls += "close" },
                    onPreview = { previews += it },
                )
            }
        }
    }

    private fun top(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun listsTopFirst() {
        show()

        val tops = listOf("layer_l3", "layer_l2", "layer_l1").map(::top)
        assertEquals(tops.sorted(), tops, "the top layer is first: $tops")
        compose.onNodeWithText("IMG_3.jpg").assertIsDisplayed()
    }

    @Test
    fun tappingALayerSelectsIt() {
        show(selectedId = "l3")
        compose.onNodeWithTag("layer_l3").assertIsSelected()
        compose.onNodeWithTag("layer_l2").assertIsNotSelected()

        compose.onNodeWithText("IMG_2.jpg").performClick()

        assertEquals(listOf("select:l2"), calls)
    }

    @Test
    fun opacityCommitsOnRelease() {
        show()

        compose.onNodeWithTag("opacity_l2").performTouchInput { swipeLeft(startX = centerX, endX = left + width * 0.25f) }

        assertTrue(previews.any { it != null && it.id == "l2" && it.opacity < 1f }, "the drag is shown: $previews")
        val updates = calls.filter { it.startsWith("update:") }
        assertEquals(1, updates.size, "one step on release: $calls")
        val opacity = updates.single().substringAfterLast(':').toFloat()
        assertTrue(opacity in 0.1f..0.6f, "$opacity")

        compose.onNodeWithContentDescription("IMG_1.jpg opacity").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        assertEquals("update:l1:0.5", calls.last())
    }

    @Test
    fun forwardBackwardDeleteCallTheirActions() {
        show(selectedId = "l2")

        compose.onNodeWithText("Bring forward").performClick()
        compose.onNodeWithText("Send backward").performClick()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf("move:l2:2", "move:l2:0", "remove:l2"), calls)
    }

    @Test
    fun theTopCannotGoForward_theBottomCannotGoBack_andNoneSelectedCannotDoEither() {
        show(selectedId = "l3")
        compose.onNodeWithText("Bring forward").assertIsNotEnabled()
        compose.onNodeWithText("Send backward").assertIsEnabled()

        selected = "l1"
        compose.onNodeWithText("Bring forward").assertIsEnabled()
        compose.onNodeWithText("Send backward").assertIsNotEnabled()

        selected = null
        for (action in listOf("Bring forward", "Send backward", "Delete")) compose.onNodeWithText(action).assertIsNotEnabled()
        compose.onNodeWithText("Add image").assertIsEnabled()
    }

    @Test
    fun addImageOpensTheGallery() {
        show(emptyList())
        compose.onNodeWithText("Put photos, stickers or a logo over your photo.").assertIsDisplayed()

        compose.onNodeWithText("Add image").performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("add", "close"), calls)
    }

    @Test
    fun twentyLayersIsTheMost() {
        show((1..ImageLayer.MAX_LAYERS).map { layerUi("l$it", it) })

        compose.onNodeWithText("Add image").assertIsNotEnabled()
        compose.onNodeWithText("Up to 20 layers").assertIsDisplayed()
    }

    @Test
    fun aLayerWhosePictureIsGoneOffersRelink() {
        show(listOf(layerUi("l1", 1, offline = true), layerUi("l2", 2)))

        compose.onNodeWithText("Not on this device").assertIsDisplayed()
        compose.onAllNodesWithTag("opacity_l1").assertCountEquals(0)
        compose.onNodeWithText("Relink").performClick()

        assertEquals(listOf("relink:a1"), calls)
    }
}
