package com.frameflow.studio.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.frameflow.studio.feature.aistudio.navigation.aiStudioScreen
import com.frameflow.studio.feature.editor.navigation.IMPORT_SKIPPED_RESULT
import com.frameflow.studio.feature.editor.navigation.editorScreen
import com.frameflow.studio.feature.editor.navigation.navigateToEditor
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.gallery.navigation.galleryScreen
import com.frameflow.studio.feature.home.navigation.HomeRoute
import com.frameflow.studio.feature.home.navigation.homeScreen
import com.frameflow.studio.feature.projects.navigation.projectsScreen
import com.frameflow.studio.feature.settings.navigation.settingsScreen
import com.frameflow.studio.feature.templates.navigation.templatesScreen

private const val TRANSITION_MS = 180

@Composable
fun FrameflowNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
        enterTransition = { fadeIn(tween(TRANSITION_MS)) },
        exitTransition = { fadeOut(tween(TRANSITION_MS)) },
        popEnterTransition = { fadeIn(tween(TRANSITION_MS)) },
        popExitTransition = { fadeOut(tween(TRANSITION_MS)) },
    ) {
        homeScreen()
        projectsScreen()
        aiStudioScreen()
        templatesScreen()
        settingsScreen()
        galleryScreen(
            onClose = { navController.popBackStack() },
            onOpenEditor = { projectId, skipped ->
                // Back from the new project goes where the gallery was opened from, not to the gallery.
                navController.navigateToEditor(projectId, skipped) { popUpTo<GalleryRoute> { inclusive = true } }
            },
            onFinished = { skipped ->
                navController.previousBackStackEntry?.savedStateHandle?.set(IMPORT_SKIPPED_RESULT, skipped)
                navController.popBackStack()
            },
        )
        editorScreen(onBack = { navController.popBackStack() })
    }
}

/** Switches tabs: one entry per tab on the back stack, each tab keeping its own state. */
fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
