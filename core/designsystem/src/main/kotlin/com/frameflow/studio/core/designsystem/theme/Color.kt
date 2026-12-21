package com.frameflow.studio.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * FRAMEFLOW colours: a neutral canvas with three surface steps, hairlines
 * instead of boxes, and a single accent that only ever marks state
 * (selection, playhead, active tab, progress).
 */
@Immutable
data class FfColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    /** The accent where it colours small text; darker than [accent] in light so it stays readable. */
    val accentText: Color,
    val onAccent: Color,
    val danger: Color,
    /** Primary buttons are monochrome: the reverse of the canvas. */
    val primaryButton: Color,
    val onPrimaryButton: Color,
    val scrim: Color,
)

val DarkFfColors = FfColors(
    isDark = true,
    canvas = Color(0xFF0B0B0C),
    surface1 = Color(0xFF141416),
    surface2 = Color(0xFF1C1C1F),
    surface3 = Color(0xFF27272B),
    hairline = Color(0xFF26262A),
    textPrimary = Color(0xFFEDEDEF),
    textSecondary = Color(0xFFA0A0A8),
    textTertiary = Color(0xFF6C6C74),
    accent = Color(0xFFE8B14A),
    accentText = Color(0xFFE8B14A),
    onAccent = Color(0xFF1C1405),
    danger = Color(0xFFE5484D),
    primaryButton = Color(0xFFEDEDEF),
    onPrimaryButton = Color(0xFF0B0B0C),
    scrim = Color(0x99000000),
)

val LightFfColors = FfColors(
    isDark = false,
    canvas = Color(0xFFFAFAF9),
    surface1 = Color(0xFFF2F2F0),
    surface2 = Color(0xFFE9E9E6),
    surface3 = Color(0xFFDEDEDA),
    hairline = Color(0xFFE2E2DE),
    textPrimary = Color(0xFF111113),
    textSecondary = Color(0xFF5E5E66),
    textTertiary = Color(0xFF8D8D95),
    accent = Color(0xFFA3650B),
    accentText = Color(0xFF8C5308),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFD7262C),
    primaryButton = Color(0xFF111113),
    onPrimaryButton = Color(0xFFFAFAF9),
    scrim = Color(0x66000000),
)

/** Maps the palette onto Material 3 so stock components (dialogs, menus, snackbars) match. */
internal fun FfColors.toMaterialScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = textPrimary,
        onPrimary = canvas,
        primaryContainer = surface3,
        onPrimaryContainer = textPrimary,
        inversePrimary = accent,
        secondary = textSecondary,
        onSecondary = canvas,
        secondaryContainer = surface3,
        onSecondaryContainer = textPrimary,
        tertiary = accent,
        onTertiary = onAccent,
        tertiaryContainer = surface3,
        onTertiaryContainer = accent,
        background = canvas,
        onBackground = textPrimary,
        surface = canvas,
        onSurface = textPrimary,
        surfaceVariant = surface2,
        onSurfaceVariant = textSecondary,
        surfaceTint = Color.Transparent,
        inverseSurface = surface3,
        inverseOnSurface = textPrimary,
        error = danger,
        onError = Color.White,
        errorContainer = surface3,
        onErrorContainer = danger,
        outline = textTertiary,
        outlineVariant = hairline,
        scrim = Color.Black,
        surfaceBright = surface3,
        surfaceDim = canvas,
        surfaceContainerLowest = canvas,
        surfaceContainerLow = surface1,
        surfaceContainer = surface1,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface3,
    )
}
