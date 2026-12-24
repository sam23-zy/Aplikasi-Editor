package com.frameflow.studio.feature.gallery.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.gallery.music.MusicPickerScreen
import com.frameflow.studio.feature.gallery.music.MusicPickerViewModel
import kotlinx.serialization.Serializable

/**
 * The music picker. For project [projectId] it offers the phone's music and the built-in library,
 * and [relinkAssetId] names the missing sound a pick replaces. With no project it hands the pick
 * back to the screen below, which lists the library itself, so it offers only the phone's music.
 */
@Serializable
data class MusicRoute(val projectId: String? = null, val relinkAssetId: String? = null) {
    val handBack: Boolean get() = projectId == null
}

fun NavController.navigateToMusic(projectId: String? = null, relinkAssetId: String? = null) {
    navigate(MusicRoute(projectId, relinkAssetId))
}

/**
 * [onPicked] gets the chosen sound's URI, a name to show for it, the asset it relinks, if any, and
 * whether the pick goes back to the screen below rather than into a project.
 */
fun NavGraphBuilder.musicScreen(
    onClose: () -> Unit,
    onPicked: (uri: String, name: String, relinkAssetId: String?, handBack: Boolean) -> Unit,
) {
    composable<MusicRoute> { entry ->
        val route = entry.toRoute<MusicRoute>()
        MusicPickerScreen(
            viewModel = hiltViewModel<MusicPickerViewModel>(),
            showLibrary = !route.handBack,
            onClose = onClose,
        ) { uri, name -> onPicked(uri, name, route.relinkAssetId, route.handBack) }
    }
}
