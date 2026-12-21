package com.frameflow.studio.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.frameflow.studio.core.designsystem.R

val Geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
)

val GeistMono = FontFamily(Font(R.font.geist_mono_medium, FontWeight.Medium))

private const val TABULAR = "tnum"

@Immutable
data class FfTypography(
    val wordmark: TextStyle,
    val title: TextStyle,
    val heading: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val sectionLabel: TextStyle,
    /** Durations and counts: tabular figures so digits do not jump. */
    val numeric: TextStyle,
    /** Timecodes in the editor. */
    val timecode: TextStyle,
)

private fun geist(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
    fontFamily = Geist,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.em,
)

val DefaultFfTypography = FfTypography(
    wordmark = geist(15, 20, FontWeight.SemiBold, spacing = 0.24),
    title = geist(24, 30, FontWeight.SemiBold, spacing = -0.02),
    heading = geist(17, 24, FontWeight.SemiBold, spacing = -0.01),
    body = geist(15, 22, FontWeight.Normal),
    bodyStrong = geist(15, 22, FontWeight.Medium),
    bodySmall = geist(13, 18, FontWeight.Normal),
    label = geist(13, 18, FontWeight.Medium),
    caption = geist(11, 14, FontWeight.Medium, spacing = 0.01),
    sectionLabel = geist(12, 16, FontWeight.Medium, spacing = 0.04),
    numeric = geist(12, 16, FontWeight.Medium).copy(fontFeatureSettings = TABULAR),
    timecode = TextStyle(
        fontFamily = GeistMono,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = TABULAR,
    ),
)

/** Material roles in Geist, for stock Material components. */
internal fun FfTypography.toMaterialTypography(): Typography = Typography(
    displayLarge = geist(48, 56, FontWeight.SemiBold, spacing = -0.02),
    displayMedium = geist(40, 48, FontWeight.SemiBold, spacing = -0.02),
    displaySmall = geist(32, 40, FontWeight.SemiBold, spacing = -0.02),
    headlineLarge = geist(28, 36, FontWeight.SemiBold, spacing = -0.02),
    headlineMedium = title,
    headlineSmall = geist(20, 26, FontWeight.SemiBold, spacing = -0.01),
    titleLarge = heading,
    titleMedium = bodyStrong,
    titleSmall = label,
    bodyLarge = body,
    bodyMedium = bodySmall,
    bodySmall = geist(12, 16, FontWeight.Normal),
    labelLarge = geist(14, 20, FontWeight.Medium),
    labelMedium = label,
    labelSmall = caption,
)
