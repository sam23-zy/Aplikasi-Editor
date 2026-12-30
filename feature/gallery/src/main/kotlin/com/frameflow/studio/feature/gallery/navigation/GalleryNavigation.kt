package com.frameflow.studio.feature.gallery.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.GalleryScreen
import com.frameflow.studio.feature.gallery.GalleryViewModel
import kotlinx.serialization.Serializable

/**
 * The gallery. [projectId] names the project to add to, relink or replace in; [assetId] the asset
 * a relink replaces; [atUs] where on the timeline an overlay goes; [templateId] the template the
 * picks fill and [slot] the one slot a pick replaces; [clipId] the main clip whose media is
 * replaced; [limit] how many may be picked, at most the mode's own limit.
 */
@Serializable
data class GalleryRoute(
    val mode: GalleryMode,
    val projectId: String? = null,
    val assetId: String? = null,
    val atUs: Long? = null,
    val templateId: String? = null,
    val slot: Int? = null,
    val clipId: String? = null,
    val limit: Int? = null,
) {
    /** How many may be picked: the [limit] asked for, within one and the mode's own limit. */
    val maxSelection: Int
        get() = limit?.coerceIn(1, mode.maxSelection) ?: mode.maxSelection
}

fun NavController.navigateToGallery(
    mode: GalleryMode,
    projectId: String? = null,
    assetId: String? = null,
    atUs: Long? = null,
    templateId: String? = null,
    slot: Int? = null,
    clipId: String? = null,
    limit: Int? = null,
    builder: NavOptionsBuilder.() -> Unit = {},
) {
    navigate(GalleryRoute(mode, projectId, assetId, atUs, templateId, slot, clipId, limit), builder)
}

/**
 * [onOpenEditor] gets a new project, how many picked items could not be read and the mode that
 * made it; [onFinished] how many could not be read when adding, relinking or replacing; [onPicked]
 * the gallery's route and the picks a mode hands over unread (Compress's video, Auto Edit's and a
 * template's media, a template slot's one item), in order, with their dates.
 */
fun NavGraphBuilder.galleryScreen(
    onClose: () -> Unit,
    onOpenEditor: (projectId: String, skipped: Int, mode: GalleryMode) -> Unit,
    onFinished: (skipped: Int) -> Unit,
    onPicked: (route: GalleryRoute, uris: List<String>, dates: List<Long>) -> Unit,
) {
    composable<GalleryRoute> { entry ->
        val route = entry.toRoute<GalleryRoute>()
        val viewModel = hiltViewModel<GalleryViewModel, GalleryViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        GalleryScreen(viewModel, onClose, { projectId, skipped -> onOpenEditor(projectId, skipped, route.mode) }, onFinished) { uris, dates ->
            onPicked(route, uris, dates)
        }
    }
}
