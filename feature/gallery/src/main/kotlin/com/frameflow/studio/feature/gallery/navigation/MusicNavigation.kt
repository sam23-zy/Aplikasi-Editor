package com.frameflow.studio.feature.gallery.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.feature.gallery.music.MusicPickerScreen
import com.frameflow.studio.feature.gallery.music.MusicPickerViewModel
import kotlinx.serialization.Serializable

/** The music picker for [projectId]; [relinkAssetId] names the missing sound a pick replaces. */
@Serializable
data class MusicRoute(val projectId: String, val relinkAssetId: String? = null)

fun NavController.navigateToMusic(projectId: String, relinkAssetId: String? = null) {
    navigate(MusicRoute(projectId, relinkAssetId))
}

/** [onPicked] gets the chosen sound's URI and the asset it relinks, if any. */
fun NavGraphBuilder.musicScreen(
    onClose: () -> Unit,
    onPicked: (uri: String, relinkAssetId: String?) -> Unit,
) {
    composable<MusicRoute> { entry ->
        val route = entry.toRoute<MusicRoute>()
        MusicPickerScreen(hiltViewModel<MusicPickerViewModel>(), onClose) { uri -> onPicked(uri, route.relinkAssetId) }
    }
}
