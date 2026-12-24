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
import kotlinx.serialization.json.Json

/** A template's own screen: it plays with numbered placeholders until the person picks their media. */
@Serializable
data class TemplateRoute(val templateId: String)

fun NavController.navigateToTemplate(templateId: String, builder: NavOptionsBuilder.() -> Unit = {}) {
    navigate(TemplateRoute(templateId), builder)
}

/**
 * A template filled with the media the person picked, [uris] in the order picked, with the
 * gallery's [dates] for them (0 when it gave none).
 */
@Serializable
data class TemplateResultRoute(val templateId: String, val uris: List<String>, val dates: List<Long>)

fun NavController.navigateToTemplateResult(
    templateId: String,
    uris: List<String>,
    dates: List<Long>,
    builder: NavOptionsBuilder.() -> Unit = {},
) {
    navigate(TemplateResultRoute(templateId, uris, dates), builder)
}

/** The key the gallery hands a [SlotPick] back under, as [SlotPick.toJson], in the result screen's saved state. */
const val TEMPLATE_SLOT_RESULT = "template_slot_pick"

/** The media the person picked for slot [slot] of a template, with the gallery's date for it (0 when none). */
@Serializable
data class SlotPick(val slot: Int, val uri: String, val dateMillis: Long) {
    fun toJson(): String = pickJson.encodeToString(serializer(), this)

    companion object {
        /** The pick [json] holds, or null when it holds none. */
        fun fromJson(json: String): SlotPick? = runCatching { pickJson.decodeFromString(serializer(), json) }.getOrNull()
    }
}

private val pickJson = Json { ignoreUnknownKeys = true }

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
