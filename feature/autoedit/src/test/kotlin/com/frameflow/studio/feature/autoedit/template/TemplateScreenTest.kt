package com.frameflow.studio.feature.autoedit.template

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TemplateScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: TemplateUiState) {
        compose.setContent {
            FrameflowTheme {
                TemplateContent(
                    state = state,
                    player = null,
                    onBack = { calls += "back" },
                    onTogglePlay = { calls += "play" },
                    onSeek = { calls += "seek $it" },
                    onUseTemplate = { calls += "use" },
                )
            }
        }
    }

    private fun ready(musicTitle: String? = "Neon Rush") = TemplateUiState(
        stage = TemplateStage.Ready,
        name = "Neon Title",
        lengthUs = 15_000_000,
        mediaSlots = 8,
        musicTitle = musicTitle,
        frame = AspectRatio.Landscape16x9,
        isPlaying = true,
        positionUs = 0,
        preparingMusic = false,
        building = false,
    )

    @Test
    fun showsTheNameLengthClipsAndMusic() {
        show(ready())

        compose.onNodeWithText("Neon Title").assertIsDisplayed()
        compose.onNodeWithText("15 s · 8 clips · Neon Rush").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_preview").assertIsDisplayed()
    }

    @Test
    fun withoutMusicTheLineSaysTheLengthAndClips() {
        show(ready(musicTitle = null).copy(mediaSlots = 1, lengthUs = 9_600_000))

        compose.onNodeWithText("10 s · 1 clip").assertIsDisplayed()
    }

    @Test
    fun useTemplateCallsItsAction() {
        show(ready())

        compose.onNodeWithText("Use template").performClick()
        compose.onNodeWithTag("auto_edit_preview").performClick()

        assertEquals(listOf("use", "play"), calls)
    }

    @Test
    fun missingOffersBack() {
        show(ready().copy(stage = TemplateStage.Missing, name = ""))

        compose.onNodeWithText("This template is no longer here").assertIsDisplayed()
        compose.onNodeWithText("Use template").assertDoesNotExist()
        compose.onNodeWithText("Back").performClick()

        assertEquals(listOf("back"), calls)
    }
}
