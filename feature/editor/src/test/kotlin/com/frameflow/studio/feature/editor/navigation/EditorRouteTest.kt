package com.frameflow.studio.feature.editor.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.Serializable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorRouteTest {
    @get:Rule
    val compose = createComposeRule()

    @Serializable
    data object Start

    private fun openAndShow(open: (androidx.navigation.NavController) -> Unit) {
        compose.setContent {
            val navController = rememberNavController()
            NavHost(navController, startDestination = Start) {
                composable<Start> { LaunchedEffect(Unit) { open(navController) } }
                composable<EditorRoute> { entry ->
                    val route = entry.toRoute<EditorRoute>()
                    Text("${route.projectId}/${route.importSkipped}/${route.startTool}")
                }
            }
        }
    }

    @Test
    fun theStartToolSurvivesNavigation() {
        openAndShow { it.navigateToEditor("p1", importSkipped = 2, startTool = EditorStartTool.SPEED) }

        compose.onNodeWithText("p1/2/SPEED").assertExists()
    }

    @Test
    fun withoutAStartToolTheEditorOpensAsItWasLeft() {
        openAndShow { it.navigateToEditor("p1") }

        compose.onNodeWithText("p1/0/null").assertExists()
    }
}
