package com.frameflow.studio.feature.settings.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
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

@Serializable
data object AiProvidersRoute

@Serializable
data object StorageRoute

@Serializable
data object PrivacyRoute

@Serializable
data object AboutRoute

@Serializable
data object LicencesRoute

fun NavController.navigateToAiOnPhone() = navigate(AiOnPhoneRoute) { launchSingleTop = true }

fun NavController.navigateToAiProviders() = navigate(AiProvidersRoute) { launchSingleTop = true }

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
    composable<AiProvidersRoute> { AiProvidersScreen(viewModel = hiltViewModel(), onBack = onBack) }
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
