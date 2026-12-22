package com.frameflow.studio.core.designsystem

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.component.FfBottomBar
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfNavItem
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    private val navItems = listOf(
        FfNavItem("Home", FfIcons.Home, FfIcons.HomeSelected),
        FfNavItem("Projects", FfIcons.Projects, FfIcons.ProjectsSelected),
        FfNavItem("Settings", FfIcons.Settings, FfIcons.SettingsSelected),
    )

    @Test
    fun button_click_invokesCallback() {
        var clicks = 0
        compose.setContent {
            FrameflowTheme { FfButton(text = "New video", onClick = { clicks++ }) }
        }

        compose.onNodeWithText("New video").performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun disabledButton_ignoresClicks() {
        var clicks = 0
        compose.setContent {
            FrameflowTheme { FfButton(text = "Export", onClick = { clicks++ }, enabled = false) }
        }

        compose.onNodeWithText("Export").assertIsNotEnabled().performClick()

        assertEquals(0, clicks)
    }

    @Test
    fun bottomBar_marksOnlyTheSelectedItem() {
        compose.setContent {
            FrameflowTheme { FfBottomBar(items = navItems, selected = 1, onSelect = {}) }
        }

        compose.onNodeWithText("Projects").assertIsSelected()
        compose.onNodeWithText("Home").assertIsNotSelected()
        compose.onNodeWithText("Settings").assertIsNotSelected()
    }

    @Test
    fun bottomBar_reportsTheTappedIndex() {
        var tapped = -1
        compose.setContent {
            FrameflowTheme { FfBottomBar(items = navItems, selected = 0, onSelect = { tapped = it }) }
        }

        compose.onNodeWithText("Settings").performClick()

        assertEquals(2, tapped)
    }

    @Test
    fun slider_reportsMovesAndTheRelease_andReadsItsValue() {
        val moves = mutableListOf<Float>()
        var releases = 0
        compose.setContent {
            FrameflowTheme {
                FfSlider(
                    value = 1f,
                    onValueChange = { moves += it },
                    onValueChangeFinished = { releases++ },
                    contentDescription = "Volume",
                    valueText = "100%",
                    valueRange = 0f..2f,
                )
            }
        }

        compose.onNodeWithContentDescription("Volume")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "100%"))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }

        assertEquals(listOf(0.5f), moves)
        assertEquals(1, releases)
    }

    @Test
    fun textFieldDialog_explainsAnEntryItCannotTake() {
        val confirmed = mutableListOf<String>()
        compose.setContent {
            FrameflowTheme {
                FfTextFieldDialog(
                    title = "Go to time",
                    initialValue = "12",
                    confirmLabel = "Go",
                    dismissLabel = "Cancel",
                    onConfirm = { confirmed += it },
                    onDismiss = {},
                    isValid = { text -> text.isNotEmpty() && text.all(Char::isDigit) },
                    helper = "Digits only",
                    errorFor = { text -> if (text.all(Char::isDigit)) null else "That has a letter in it" },
                )
            }
        }

        compose.onNodeWithText("Digits only").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("12a")
        compose.onNodeWithText("That has a letter in it").assertExists()
        compose.onNodeWithText("Digits only").assertDoesNotExist()
        compose.onNodeWithText("Go").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("90")
        compose.onNodeWithText("That has a letter in it").assertDoesNotExist()
        compose.onNodeWithText("Go").assertIsEnabled().performClick()

        assertEquals(listOf("90"), confirmed)
    }
}
