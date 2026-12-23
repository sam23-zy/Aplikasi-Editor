package com.frameflow.studio.feature.gallery.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.GalleryScreen
import com.frameflow.studio.feature.gallery.GalleryViewModel
import kotlinx.serialization.Serializable

/**
 * The gallery. [projectId] names the project to add to or relink in; [assetId] the asset a
 * relink replaces; [atUs] where on the timeline an overlay goes.
 */
@Serializable
data class GalleryRoute(
    val mode: GalleryMode,
    val projectId: String? = null,
    val assetId: String? = null,
    val atUs: Long? = null,
)

fun NavController.navigateToGallery(mode: GalleryMode, projectId: String? = null, assetId: String? = null, atUs: Long? = null) {
    navigate(GalleryRoute(mode, projectId, assetId, atUs))
}

/**
 * [onOpenEditor] gets a new project, how many picked items could not be read and the mode that
 * made it; [onFinished] how many could not be read when adding or relinking; [onPicked] the video
 * picked for Compress.
 */
fun NavGraphBuilder.galleryScreen(
    onClose: () -> Unit,
    onOpenEditor: (projectId: String, skipped: Int, mode: GalleryMode) -> Unit,
    onFinished: (skipped: Int) -> Unit,
    onPicked: (uri: String) -> Unit,
) {
    composable<GalleryRoute> { entry ->
        val route = entry.toRoute<GalleryRoute>()
        val viewModel = hiltViewModel<GalleryViewModel, GalleryViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        )
        GalleryScreen(viewModel, onClose, { projectId, skipped -> onOpenEditor(projectId, skipped, route.mode) }, onFinished, onPicked)
    }
}
