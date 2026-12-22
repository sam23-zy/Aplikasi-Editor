package com.frameflow.studio.feature.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import kotlinx.coroutines.launch

/** Settings, bound to its [SettingsViewModel]; Help opens the project's GitHub issues. */
@Composable
internal fun SettingsScreen(
    viewModel: SettingsViewModel,
    versionName: String,
    onOpenStorage: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val supportUrl = stringResource(R.string.settings_support_url)
    val noBrowser = stringResource(R.string.settings_no_browser)
    val saveFailed = stringResource(R.string.settings_save_failed)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The language can also change in Android's own settings, which recreates this screen.
    LaunchedEffect(viewModel) { viewModel.refreshLanguage() }
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.saveFailures.collect { snackbar.showSnackbar(saveFailed) }
        }
    }
    Box(Modifier.fillMaxSize()) {
        SettingsContent(
            state = state,
            versionName = versionName,
            onThemeChange = viewModel::setTheme,
            onLanguageChange = viewModel::setLanguage,
            onResolutionChange = viewModel::setResolution,
            onFrameRateChange = viewModel::setFrameRate,
            onAspectChange = viewModel::setAspect,
            onPhotoDurationChange = viewModel::setPhotoDuration,
            onOpenStorage = onOpenStorage,
            onOpenPrivacy = onOpenPrivacy,
            onOpenHelp = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, supportUrl.toUri()))
                } catch (_: ActivityNotFoundException) {
                    scope.launch { snackbar.showSnackbar(noBrowser) }
                }
            },
            onOpenAbout = onOpenAbout,
        )
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** The setting whose choices are open. */
private enum class SettingsChoice { THEME, LANGUAGE, RESOLUTION, FRAME_RATE, ASPECT, PHOTO_DURATION }

@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    versionName: String,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onResolutionChange: (ResolutionPreset) -> Unit,
    onFrameRateChange: (Int) -> Unit,
    onAspectChange: (AspectChoice) -> Unit,
    onPhotoDurationChange: (Long) -> Unit,
    onOpenStorage: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var choice by rememberSaveable { mutableStateOf<SettingsChoice?>(null) }
    val spacing = FrameflowTheme.spacing
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = stringResource(R.string.settings_title), large = true)
        if (!state.loaded) return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = spacing.xxl)) {
            item(key = "appearance") {
                FfSectionHeader(stringResource(R.string.settings_section_appearance))
                FfListRow(
                    title = stringResource(R.string.settings_theme),
                    subtitle = themeLabel(state.theme),
                    onClick = { choice = SettingsChoice.THEME },
                )
            }
            item(key = "language") {
                FfSectionHeader(stringResource(R.string.settings_section_language))
                FfListRow(
                    title = stringResource(R.string.settings_language),
                    subtitle = languageLabel(state.language),
                    onClick = { choice = SettingsChoice.LANGUAGE },
                )
            }
            item(key = "new_projects") {
                FfSectionHeader(stringResource(R.string.settings_section_new_projects))
                FfListRow(
                    title = stringResource(R.string.settings_resolution),
                    subtitle = resolutionLabel(state.resolution),
                    onClick = { choice = SettingsChoice.RESOLUTION },
                )
                FfListRow(
                    title = stringResource(R.string.settings_frame_rate),
                    subtitle = frameRateLabel(state.frameRate),
                    onClick = { choice = SettingsChoice.FRAME_RATE },
                )
                FfListRow(
                    title = stringResource(R.string.settings_aspect),
                    subtitle = aspectLabel(state.aspect),
                    onClick = { choice = SettingsChoice.ASPECT },
                )
                FfListRow(
                    title = stringResource(R.string.settings_photo_duration),
                    subtitle = photoDurationLabel(state.photoDurationMs),
                    onClick = { choice = SettingsChoice.PHOTO_DURATION },
                )
                Text(
                    text = stringResource(R.string.settings_new_projects_note),
                    modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.sm),
                    style = FrameflowTheme.typography.bodySmall,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
            item(key = "storage_privacy") {
                FfSectionHeader(stringResource(R.string.settings_section_storage_privacy))
                FfListRow(
                    title = stringResource(R.string.settings_storage),
                    subtitle = stringResource(R.string.settings_storage_summary),
                    onClick = onOpenStorage,
                )
                FfListRow(
                    title = stringResource(R.string.settings_privacy),
                    subtitle = stringResource(R.string.settings_privacy_summary),
                    onClick = onOpenPrivacy,
                )
            }
            item(key = "about") {
                FfSectionHeader(stringResource(R.string.settings_section_about))
                FfListRow(
                    title = stringResource(R.string.settings_help),
                    subtitle = stringResource(R.string.settings_help_summary),
                    onClick = onOpenHelp,
                )
                FfListRow(
                    title = stringResource(R.string.settings_about),
                    subtitle = stringResource(R.string.settings_about_summary, versionName),
                    onClick = onOpenAbout,
                )
            }
        }
    }

    val close = { choice = null }
    when (choice) {
        SettingsChoice.THEME -> ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.SYSTEM),
            selected = state.theme,
            label = { themeLabel(it) },
            onSelect = { close(); onThemeChange(it) },
            onDismiss = close,
        )
        SettingsChoice.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries,
            selected = state.language,
            label = { languageLabel(it) },
            onSelect = { close(); onLanguageChange(it) },
            onDismiss = close,
        )
        SettingsChoice.RESOLUTION -> ChoiceDialog(
            title = stringResource(R.string.settings_resolution),
            options = state.resolutions,
            selected = state.resolution,
            label = { resolutionLabel(it) },
            onSelect = { close(); onResolutionChange(it) },
            onDismiss = close,
        )
        SettingsChoice.FRAME_RATE -> ChoiceDialog(
            title = stringResource(R.string.settings_frame_rate),
            options = state.frameRates,
            selected = state.frameRate,
            label = { frameRateLabel(it) },
            onSelect = { close(); onFrameRateChange(it) },
            onDismiss = close,
        )
        SettingsChoice.ASPECT -> ChoiceDialog(
            title = stringResource(R.string.settings_aspect),
            options = AspectChoice.entries,
            selected = state.aspect,
            label = { aspectLabel(it) },
            onSelect = { close(); onAspectChange(it) },
            onDismiss = close,
        )
        SettingsChoice.PHOTO_DURATION -> ChoiceDialog(
            title = stringResource(R.string.settings_photo_duration),
            options = AppSettings.PHOTO_DURATIONS_MS,
            selected = state.photoDurationMs,
            label = { photoDurationLabel(it) },
            onSelect = { close(); onPhotoDurationChange(it) },
            onDismiss = close,
        )
        null -> Unit
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.DARK -> R.string.settings_theme_dark
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.SYSTEM -> R.string.settings_theme_system
    },
)

/** Each language in its own name, so it can be found whatever the current one is. */
@Composable
private fun languageLabel(language: AppLanguage): String = stringResource(
    when (language) {
        AppLanguage.SYSTEM -> R.string.settings_language_system
        AppLanguage.ENGLISH -> R.string.settings_language_english
        AppLanguage.MALAY -> R.string.settings_language_malay
        AppLanguage.INDONESIAN -> R.string.settings_language_indonesian
    },
)

@Composable
private fun resolutionLabel(resolution: ResolutionPreset): String = stringResource(
    when (resolution) {
        ResolutionPreset.P480 -> R.string.settings_resolution_480
        ResolutionPreset.P720 -> R.string.settings_resolution_720
        ResolutionPreset.P1080 -> R.string.settings_resolution_1080
        ResolutionPreset.P1440 -> R.string.settings_resolution_1440
        ResolutionPreset.P2160 -> R.string.settings_resolution_2160
    },
)

@Composable
private fun frameRateLabel(fps: Int): String = stringResource(R.string.settings_frame_rate_value, fps)

@Composable
private fun aspectLabel(aspect: AspectChoice): String = stringResource(
    when (aspect) {
        AspectChoice.AUTO -> R.string.settings_aspect_auto
        AspectChoice.R9_16 -> R.string.settings_aspect_9_16
        AspectChoice.R16_9 -> R.string.settings_aspect_16_9
        AspectChoice.R1_1 -> R.string.settings_aspect_1_1
        AspectChoice.R4_5 -> R.string.settings_aspect_4_5
        AspectChoice.R21_9 -> R.string.settings_aspect_21_9
    },
)

@Composable
private fun photoDurationLabel(durationMs: Long): String {
    val seconds = (durationMs / 1_000).toInt()
    return pluralStringResource(R.plurals.settings_photo_duration_value, seconds, seconds)
}
