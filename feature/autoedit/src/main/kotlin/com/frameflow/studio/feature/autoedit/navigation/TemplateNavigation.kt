package com.frameflow.studio.feature.autoedit.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.autoedit.template.TemplateScreen
import com.frameflow.studio.feature.autoedit.template.TemplateViewModel
import kotlinx.serialization.Serializable

/** A template's own screen: it plays with numbered placeholders until the person picks their media. */
@Serializable
data class TemplateRoute(val templateId: String)

fun NavController.navigateToTemplate(templateId: String, builder: NavOptionsBuilder.() -> Unit = {}) {
    navigate(TemplateRoute(templateId), builder)
}

/** [onUseTemplate] opens the gallery to pick up to [slots][onUseTemplate] items for the template. */
fun NavGraphBuilder.templateScreen(onBack: () -> Unit, onUseTemplate: (templateId: String, slots: Int) -> Unit) {
    composable<TemplateRoute> { entry ->
        val route = entry.toRoute<TemplateRoute>()
        val viewModel = hiltViewModel<TemplateViewModel, TemplateViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        TemplateScreen(viewModel = viewModel, onBack = onBack, onUseTemplate = onUseTemplate)
    }
}
