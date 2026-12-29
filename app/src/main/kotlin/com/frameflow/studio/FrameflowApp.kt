package com.frameflow.studio

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.frameflow.studio.core.designsystem.component.FfBottomBar
import com.frameflow.studio.core.designsystem.component.FfNavItem
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.ui.TestTags
import com.frameflow.studio.navigation.FrameflowNavHost
import com.frameflow.studio.navigation.TopLevelDestination
import com.frameflow.studio.navigation.navigateToTopLevel

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FrameflowApp(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = backStackEntry?.destination?.topLevelDestination()
    val tabs = TopLevelDestination.entries
    val items = tabs.map { FfNavItem(stringResource(it.label), it.icon, it.selectedIcon, TestTags.tab(it.name)) }

    Scaffold(
        // Test tags become resource ids, for UI Automator and the benchmark journeys.
        modifier = modifier.semantics { testTagsAsResourceId = true },
        containerColor = FrameflowTheme.colors.canvas,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            // Only the five tab screens show the bar; editor, gallery and sub-pages use the full height.
            if (currentTab != null) {
                FfBottomBar(
                    items = items,
                    selected = currentTab.ordinal,
                    onSelect = { navController.navigateToTopLevel(tabs[it]) },
                )
            }
        },
    ) { padding ->
        FrameflowNavHost(
            navController = navController,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
        )
    }
}

private fun NavDestination.topLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { tab -> hierarchy.any { it.hasRoute(tab.routeClass) } }
