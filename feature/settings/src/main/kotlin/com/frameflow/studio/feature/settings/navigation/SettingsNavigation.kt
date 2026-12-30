package com.frameflow.studio.feature.settings.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.feature.settings.AboutContent
import com.frameflow.studio.feature.settings.AppInfo
import com.frameflow.studio.feature.settings.LicencesContent
import com.frameflow.studio.feature.settings.PrivacyContent
import com.frameflow.studio.feature.settings.SettingsScreen
import com.frameflow.studio.feature.settings.StorageScreen
import com.frameflow.studio.feature.settings.ai.AiOnPhoneScreen
import com.frameflow.studio.feature.settings.ai.AiProvidersScreen
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

@Serializable
data object AiOnPhoneRoute

/**
 * Settings › AI providers, opened at the section of the provider named [focus] (an
 * [AiProviderId]'s name), or at the top when it is null or names none.
 */
@Serializable
data class AiProvidersRoute(val focus: String? = null)

@Serializable
data object StorageRoute

@Serializable
data object PrivacyRoute

@Serializable
data object AboutRoute

@Serializable
data object LicencesRoute

fun NavController.navigateToAiOnPhone() = navigate(AiOnPhoneRoute) { launchSingleTop = true }

/** Opens Settings › AI providers, at [focus]'s section when it is given. */
fun NavController.navigateToAiProviders(focus: AiProviderId? = null, builder: NavOptionsBuilder.() -> Unit = {}) =
    navigate(AiProvidersRoute(focus?.name)) {
        launchSingleTop = true
        builder()
    }

fun NavController.navigateToStorage() = navigate(StorageRoute) { launchSingleTop = true }

fun NavController.navigateToPrivacy() = navigate(PrivacyRoute) { launchSingleTop = true }

fun NavController.navigateToAbout() = navigate(AboutRoute) { launchSingleTop = true }

fun NavController.navigateToLicences() = navigate(LicencesRoute) { launchSingleTop = true }

fun NavGraphBuilder.settingsScreen(
    appInfo: AppInfo,
    onOpenAiOnPhone: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    composable<SettingsRoute> {
        SettingsScreen(
            viewModel = hiltViewModel(),
            versionName = appInfo.versionName,
            onOpenAiOnPhone = onOpenAiOnPhone,
            onOpenAiProviders = onOpenAiProviders,
            onOpenStorage = onOpenStorage,
            onOpenPrivacy = onOpenPrivacy,
            onOpenAbout = onOpenAbout,
        )
    }
}

fun NavGraphBuilder.aiOnPhoneScreen(onBack: () -> Unit) {
    composable<AiOnPhoneRoute> { AiOnPhoneScreen(viewModel = hiltViewModel(), onBack = onBack) }
}

fun NavGraphBuilder.aiProvidersScreen(onBack: () -> Unit) {
    composable<AiProvidersRoute> { entry ->
        AiProvidersScreen(viewModel = hiltViewModel(), focus = entry.toRoute<AiProvidersRoute>().focus, onBack = onBack)
    }
}

fun NavGraphBuilder.storageScreen(onBack: () -> Unit) {
    composable<StorageRoute> { StorageScreen(viewModel = hiltViewModel(), onBack = onBack) }
}

fun NavGraphBuilder.privacyScreen(onBack: () -> Unit) {
    composable<PrivacyRoute> { PrivacyContent(onBack = onBack) }
}

fun NavGraphBuilder.aboutScreen(appInfo: AppInfo, onBack: () -> Unit, onOpenLicences: () -> Unit) {
    composable<AboutRoute> { AboutContent(appInfo = appInfo, onBack = onBack, onOpenLicences = onOpenLicences) }
}

fun NavGraphBuilder.licencesScreen(onBack: () -> Unit) {
    composable<LicencesRoute> { LicencesContent(onBack = onBack) }
}
