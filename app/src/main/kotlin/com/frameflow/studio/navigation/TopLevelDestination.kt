package com.frameflow.studio.navigation

import androidx.annotation.StringRes
import com.frameflow.studio.R
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.feature.aistudio.navigation.AiStudioRoute
import com.frameflow.studio.feature.home.navigation.HomeRoute
import com.frameflow.studio.feature.projects.navigation.ProjectsRoute
import com.frameflow.studio.feature.settings.navigation.SettingsRoute
import com.frameflow.studio.feature.templates.navigation.TemplatesRoute
import kotlin.reflect.KClass

/** The five tabs of the bottom bar, in order. */
enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    @param:StringRes val label: Int,
    val icon: FfIcon,
    val selectedIcon: FfIcon,
) {
    HOME(HomeRoute, HomeRoute::class, R.string.nav_home, FfIcons.Home, FfIcons.HomeSelected),
    PROJECTS(ProjectsRoute(), ProjectsRoute::class, R.string.nav_projects, FfIcons.Projects, FfIcons.ProjectsSelected),
    AI_STUDIO(AiStudioRoute, AiStudioRoute::class, R.string.nav_ai_studio, FfIcons.AiStudio, FfIcons.AiStudioSelected),
    TEMPLATES(TemplatesRoute, TemplatesRoute::class, R.string.nav_templates, FfIcons.Templates, FfIcons.TemplatesSelected),
    SETTINGS(SettingsRoute, SettingsRoute::class, R.string.nav_settings, FfIcons.Settings, FfIcons.SettingsSelected),
}
