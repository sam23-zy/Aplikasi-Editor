package com.frameflow.studio.feature.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import java.text.NumberFormat

/** A speed as "2×", "0.5×" or "1.25×", in the person's number format. */
@Composable
@ReadOnlyComposable
internal fun speedLabel(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(speed.toDouble())
    return stringResource(R.string.editor_speed_value, number)
}
