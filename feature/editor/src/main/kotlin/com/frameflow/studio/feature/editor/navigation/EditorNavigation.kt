package com.frameflow.studio.feature.editor.navigation

import androidx.annotation.Keep
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.EditorScreen
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable

/**
 * The project workspace. [importSkipped] picked items could not be read when the project was made;
 * [startTool] is the quick tool it was made for.
 */
@Serializable
data class EditorRoute(val projectId: String, val importSkipped: Int = 0, val startTool: EditorStartTool? = null)

/**
 * How a project made by a quick tool opens: its clip selected with the trim handles out; for
 * [SPEED] the Speed panel open too, and for [SCENES] the clip's scenes being found. [SMART_CROP]
 * turns the frame to the other orientation from the clip's and follows its faces, with the Ratio
 * panel open, and [CAPTIONS] opens the Captions panel with the Auto captions sheet over it. A photo
 * project opens with [CUT_OUT]'s tool finding its subject, [RETOUCH]'s finding its faces, or
 * [ERASE], [UPSCALE] or [ENHANCE] open. Kept by name because navigation looks route enums up by class name.
 */
@Keep
enum class EditorStartTool { TRIM, SPEED, SCENES, CUT_OUT, RETOUCH, SMART_CROP, CAPTIONS, ERASE, UPSCALE, ENHANCE }

/**
 * Saved-state key a screen opened from the editor (the gallery adding or relinking) sets on
 * the editor's entry: how many picked items could not be read.
 */
const val IMPORT_SKIPPED_RESULT = "frameflow.import_skipped"

/**
 * Saved-state key the music picker's result is set under on the editor's entry: an
 * `ArrayList<String>` of the picked sound's URI and the asset it relinks, or "" when it adds.
 */
const val AUDIO_PICK_RESULT = "frameflow.audio_pick"

fun NavController.navigateToEditor(
    projectId: String,
    importSkipped: Int = 0,
    startTool: EditorStartTool? = null,
    builder: NavOptionsBuilder.() -> Unit = {},
) {
    navigate(EditorRoute(projectId, importSkipped, startTool), builder)
}

/**
 * [onAddMedia] opens the gallery to add to the project; [onRelink] to replace an offline
 * photo or video with media of the same [MediaKind]; [onExport] opens the project's Export
 * screen; [onPickMusic] opens the music picker to add sound, or to replace missing sound
 * [relinkAssetId], answering with [AUDIO_PICK_RESULT]; [onAddOverlay] opens the gallery for one
 * photo or video to put over the picture at `atUs`, answering with [IMPORT_SKIPPED_RESULT];
 * [onReplaceClip] opens it for one to put in place of main clip `clipId`'s media, which it does
 * through the project's session; [onOpenAiProviders] opens Settings › AI providers to add a key.
 */
fun NavGraphBuilder.editorScreen(
    onBack: () -> Unit,
    onAddMedia: (projectId: String) -> Unit,
    onRelink: (projectId: String, assetId: String, kind: MediaKind) -> Unit,
    onAddLayers: (projectId: String) -> Unit,
    onExport: (projectId: String) -> Unit,
    onPickMusic: (projectId: String, relinkAssetId: String?) -> Unit,
    onAddOverlay: (projectId: String, atUs: Long) -> Unit,
    onReplaceClip: (projectId: String, clipId: String) -> Unit,
    onPickCutoutPhoto: (projectId: String) -> Unit,
    onOpenAiProviders: () -> Unit,
) {
    composable<EditorRoute> { entry ->
        val route = entry.toRoute<EditorRoute>()
        val viewModel = hiltViewModel<EditorViewModel, EditorViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        LaunchedEffect(entry, viewModel) {
            val results = entry.savedStateHandle
            results.getStateFlow<Int?>(IMPORT_SKIPPED_RESULT, null).filterNotNull().collect { skipped ->
                // Cleared rather than removed, so the next result reaches this same flow.
                results[IMPORT_SKIPPED_RESULT] = null
                viewModel.onMediaAdded(skipped)
            }
        }
        LaunchedEffect(entry, viewModel) {
            val results = entry.savedStateHandle
            results.getStateFlow<ArrayList<String>?>(AUDIO_PICK_RESULT, null).filterNotNull().collect { picked ->
                results[AUDIO_PICK_RESULT] = null
                val uri = picked.getOrNull(0) ?: return@collect
                viewModel.onAudioPicked(uri, picked.getOrNull(1)?.takeIf { it.isNotEmpty() })
            }
        }
        EditorScreen(
            viewModel = viewModel,
            onBack = onBack,
            onAddMedia = { onAddMedia(route.projectId) },
            onRelink = { assetId, kind -> onRelink(route.projectId, assetId, kind) },
            onAddLayers = { onAddLayers(route.projectId) },
            onExport = { onExport(route.projectId) },
            onPickMusic = { onPickMusic(route.projectId, it) },
            onAddOverlay = { atUs -> onAddOverlay(route.projectId, atUs) },
            onReplaceClip = onReplaceClip,
            onPickCutoutPhoto = onPickCutoutPhoto,
            onOpenAiProviders = onOpenAiProviders,
        )
    }
}
