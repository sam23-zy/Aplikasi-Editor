package com.frameflow.studio.feature.autoedit.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.autoedit.template.TemplateResultScreen
import com.frameflow.studio.feature.autoedit.template.TemplateResultViewModel
import com.frameflow.studio.feature.autoedit.template.TemplateScreen
import com.frameflow.studio.feature.autoedit.template.TemplateViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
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

/**
 * Hands each pick the gallery answers with in [TEMPLATE_SLOT_RESULT] to [onPicked], once: the
 * result is cleared as it is read, and what does not read as a pick is dropped.
 */
internal suspend fun SavedStateHandle.collectSlotPicks(onPicked: (SlotPick) -> Unit) {
    getStateFlow<String?>(TEMPLATE_SLOT_RESULT, null).filterNotNull().collect { json ->
        // Cleared rather than removed, so the next result reaches this same flow.
        set(TEMPLATE_SLOT_RESULT, null)
        SlotPick.fromJson(json)?.let(onPicked)
    }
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

/**
 * [onReplaceSlot] opens the gallery for one item for a slot, to answer with [TEMPLATE_SLOT_RESULT];
 * [onPickMusic] opens the music picker to answer with [AUTO_EDIT_MUSIC_RESULT]. [onOpenEditor] opens
 * the saved project in the editor and [onOpenExport] its export screen over the editor.
 */
fun NavGraphBuilder.templateResultScreen(
    onBack: () -> Unit,
    onReplaceSlot: (slot: Int) -> Unit,
    onPickMusic: () -> Unit,
    onOpenEditor: (projectId: String) -> Unit,
    onOpenExport: (projectId: String) -> Unit,
) {
    composable<TemplateResultRoute> { entry ->
        val route = entry.toRoute<TemplateResultRoute>()
        val viewModel = hiltViewModel<TemplateResultViewModel, TemplateResultViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        LaunchedEffect(entry, viewModel) {
            launch { entry.savedStateHandle.collectPickedMusic(viewModel::onMusicPicked) }
            entry.savedStateHandle.collectSlotPicks(viewModel::onSlotPicked)
        }
        TemplateResultScreen(
            viewModel = viewModel,
            onBack = onBack,
            onReplaceSlot = onReplaceSlot,
            onPickMusic = onPickMusic,
            onOpenEditor = onOpenEditor,
            onOpenExport = onOpenExport,
        )
    }
}
