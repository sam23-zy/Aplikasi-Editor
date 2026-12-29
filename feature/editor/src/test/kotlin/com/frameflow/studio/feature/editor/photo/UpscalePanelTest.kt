package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.feature.editor.EnhanceUi
import com.frameflow.studio.feature.editor.UpscaleUi
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class UpscalePanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var upscale by mutableStateOf(UpscaleUi(800, 600, allowed = true, key = KeyState.SAVED))
    private var enhance by mutableStateOf(EnhanceUi(800, 600, allowed = true, key = KeyState.SAVED))

    /** The panel's button, not its title, which reads the same. */
    private fun button(text: String) = hasText(text) and hasClickAction()

    private fun showUpscale() = compose.setContent {
        FrameflowTheme {
            UpscalePanel(
                upscale = upscale,
                onFactor = { calls += "factor:$it" },
                onUpscale = { calls += "upscale" },
                onAddKey = { calls += "addKey" },
                onDone = { calls += "done" },
            )
        }
    }

    private fun showEnhance() = compose.setContent {
        FrameflowTheme {
            EnhancePanel(
                enhance = enhance,
                onDescription = { calls += "description:$it" },
                onEnhance = { calls += "enhance" },
                onAddKey = { calls += "addKey" },
                onDone = { calls += "done" },
            )
        }
    }

    @Test
    fun upscaleShowsTheSizesAndTheFactor() {
        showUpscale()

        compose.onNodeWithText("2×").assertIsSelected()
        compose.onNodeWithText("800 × 600 → 1600 × 1200").assertExists()
        compose.onNodeWithText("Uses Stability AI").assertExists()
        compose.onNodeWithText("4×").performClick()
        upscale = upscale.copy(factor = 4)
        compose.onNodeWithText("800 × 600 → 3200 × 2400").assertExists()
        compose.onNode(button("Upscale")).performClick()

        assertEquals(listOf("factor:4", "upscale"), calls)
    }

    @Test
    fun aLargePhotoSaysWhyInsteadOfUpscale() {
        upscale = UpscaleUi(4000, 3000, allowed = false, key = KeyState.SAVED)
        showUpscale()

        compose.onNodeWithText(
            "This photo is already large (4000 × 3000). Upscale works on photos up to 1 megapixel, at most 1536 px on a side.",
        ).assertExists()
        compose.onNode(button("Upscale")).assertDoesNotExist()
        compose.onNodeWithText("2×").assertDoesNotExist()
    }

    @Test
    fun aTinyPhotoSaysItIsTooSmall() {
        upscale = UpscaleUi(20, 600, allowed = false, key = KeyState.SAVED)
        showUpscale()

        compose.onNodeWithText("This photo is too small to upscale (20 × 600). Each side needs at least 32 px.").assertExists()
    }

    @Test
    fun withoutAKeyUpscaleSaysWhereToAddOne() {
        upscale = upscale.copy(key = KeyState.NOT_SET)
        showUpscale()

        compose.onNode(button("Upscale")).assertDoesNotExist()
        compose.onNodeWithText("Add key").performClick()
        assertEquals(listOf("addKey"), calls)
    }

    @Test
    fun enhanceTakesADescription() {
        showEnhance()

        compose.onNodeWithText("Describe the photo (optional)").assertExists()
        compose.onNodeWithTag("enhance_description").performTextReplacement("a cat")
        compose.onNode(button("Enhance")).performClick()

        assertEquals(listOf("description:a cat", "enhance"), calls)
    }

    @Test
    fun aPhotoEnhanceRefusesSaysWhy() {
        enhance = EnhanceUi(1000, 300, allowed = false, key = KeyState.SAVED)
        showEnhance()

        compose.onNodeWithText(
            "Enhance works on photos up to 1 megapixel, at least 64 px on each side and no longer than 2.5 to 1.",
        ).assertExists()
        compose.onNode(button("Enhance")).assertDoesNotExist()
    }

    @Test
    fun withoutAKeyEnhanceSaysWhereToAddOne() {
        enhance = enhance.copy(key = KeyState.ENTER_AGAIN)
        showEnhance()

        compose.onNodeWithText("Enter your Stability AI key again in Settings › AI providers.").assertExists()
        compose.onNode(button("Enhance")).assertDoesNotExist()
    }

    @Test
    fun anUpscaledPhotoCanBeReported() {
        upscale = upscale.copy(isResult = true)
        showUpscale()

        compose.onNode(button("Report")).performClick()

        compose.onNodeWithText("Report this result").assertExists()
    }

    @Test
    fun anEnhancedPhotoCanBeReported() {
        enhance = enhance.copy(isResult = true)
        showEnhance()

        compose.onNode(button("Report")).performClick()

        compose.onNodeWithText("Report this result").assertExists()
    }

    @Test
    fun anUpscaledPhotoTooLargeToUpscaleAgainCanStillBeReported() {
        upscale = UpscaleUi(4000, 3000, allowed = false, key = KeyState.SAVED, isResult = true)
        showUpscale()

        compose.onNode(button("Report")).performClick()

        compose.onNodeWithText("Report this result").assertExists()
    }

    @Test
    fun anEnhancedPhotoTooLargeToEnhanceAgainCanStillBeReported() {
        enhance = EnhanceUi(1000, 300, allowed = false, key = KeyState.SAVED, isResult = true)
        showEnhance()

        compose.onNode(button("Report")).performClick()

        compose.onNodeWithText("Report this result").assertExists()
    }

    @Test
    fun aPhotoMadeElsewhereHasNothingToReport() {
        showUpscale()

        compose.onNodeWithText("Report").assertDoesNotExist()
    }
}
