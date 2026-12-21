package com.frameflow.studio.core.designsystem

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.component.FfBottomBar
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfNavItem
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
}
