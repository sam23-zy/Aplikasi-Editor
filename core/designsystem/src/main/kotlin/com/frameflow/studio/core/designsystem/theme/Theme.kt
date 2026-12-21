package com.frameflow.studio.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.frameflow.studio.core.model.ThemeMode

private val LocalFfColors = staticCompositionLocalOf { DarkFfColors }
private val LocalFfTypography = staticCompositionLocalOf { DefaultFfTypography }
private val LocalFfSpacing = staticCompositionLocalOf { FfSpacing() }
private val LocalFfShapes = staticCompositionLocalOf { FfShapes() }

@Composable
fun FrameflowTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkFfColors else LightFfColors
    val typography = DefaultFfTypography
    val shapes = remember { FfShapes() }
    val colorScheme = remember(colors) { colors.toMaterialScheme() }
    CompositionLocalProvider(
        LocalFfColors provides colors,
        LocalFfTypography provides typography,
        LocalFfSpacing provides FfSpacing(),
        LocalFfShapes provides shapes,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = remember { typography.toMaterialTypography() },
            shapes = remember { shapes.toMaterialShapes() },
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.textPrimary, content = content)
        }
    }
}

object FrameflowTheme {
    val colors: FfColors
        @Composable @ReadOnlyComposable
        get() = LocalFfColors.current

    val typography: FfTypography
        @Composable @ReadOnlyComposable
        get() = LocalFfTypography.current

    val spacing: FfSpacing
        @Composable @ReadOnlyComposable
        get() = LocalFfSpacing.current

    val shapes: FfShapes
        @Composable @ReadOnlyComposable
        get() = LocalFfShapes.current
}
