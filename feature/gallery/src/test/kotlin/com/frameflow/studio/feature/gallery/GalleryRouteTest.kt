package com.frameflow.studio.feature.gallery

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.gallery.navigation.navigateToGallery
import kotlinx.serialization.Serializable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GalleryRouteTest {
    @get:Rule
    val compose = createComposeRule()

    @Serializable
    data object Start

    @Test
    fun theModeAndTheProjectSurviveNavigation() {
        compose.setContent {
            val navController = rememberNavController()
            NavHost(navController, startDestination = Start) {
                composable<Start> { LaunchedEffect(Unit) { navController.navigateToGallery(GalleryMode.RELINK_IMAGE, "p1", "a1") } }
                composable<GalleryRoute> { entry ->
                    val route = entry.toRoute<GalleryRoute>()
                    Text("${route.mode}/${route.projectId}/${route.assetId}")
                }
            }
        }

        compose.onNodeWithText("RELINK_IMAGE/p1/a1").assertExists()
    }

    @Test
    fun atUsSurvivesNavigation() {
        compose.setContent {
            val navController = rememberNavController()
            NavHost(navController, startDestination = Start) {
                composable<Start> { LaunchedEffect(Unit) { navController.navigateToGallery(GalleryMode.ADD_OVERLAY, "p1", atUs = 1_500_000) } }
                composable<GalleryRoute> { entry ->
                    val route = entry.toRoute<GalleryRoute>()
                    Text("${route.mode}/${route.projectId}/${route.atUs}")
                }
            }
        }

        compose.onNodeWithText("ADD_OVERLAY/p1/1500000").assertExists()
    }
}
