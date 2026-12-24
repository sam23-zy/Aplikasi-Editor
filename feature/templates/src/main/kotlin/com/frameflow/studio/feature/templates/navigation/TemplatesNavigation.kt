package com.frameflow.studio.feature.templates.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.frameflow.studio.feature.templates.TemplatesScreen
import kotlinx.serialization.Serializable

@Serializable
data object TemplatesRoute

/** The Templates tab; tapping a poster gives [onOpenTemplate] its template's id. */
fun NavGraphBuilder.templatesScreen(onOpenTemplate: (String) -> Unit) {
    composable<TemplatesRoute> { TemplatesScreen(viewModel = hiltViewModel(), onOpenTemplate = onOpenTemplate) }
}
