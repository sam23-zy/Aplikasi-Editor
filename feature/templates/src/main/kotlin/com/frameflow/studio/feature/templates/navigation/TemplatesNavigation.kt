package com.frameflow.studio.feature.templates.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.templates.TemplatesScreen
import kotlinx.serialization.Serializable

@Serializable
data object TemplatesRoute

fun NavGraphBuilder.templatesScreen() {
    composable<TemplatesRoute> { TemplatesScreen() }
}
