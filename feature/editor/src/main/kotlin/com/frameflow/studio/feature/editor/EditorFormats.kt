package com.frameflow.studio.feature.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.model.TimeFormat
import java.text.NumberFormat

/** A speed as "2×", "0.5×" or "1.25×", in the person's number format. */
@Composable
@ReadOnlyComposable
internal fun speedLabel(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(speed.toDouble())
    return stringResource(R.string.editor_speed_value, number)
}

/** A length as "3.5 s" under a minute, and as "1:05" from a minute. */
@Composable
@ReadOnlyComposable
internal fun lengthLabel(us: Long): String {
    if (us >= 60_000_000) return TimeFormat.duration(us)
    val locale = LocalConfiguration.current.locales[0]
    val number = NumberFormat.getNumberInstance(locale)
        .apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
        .format(us.coerceAtLeast(0) / 1_000_000.0)
    return stringResource(R.string.editor_seconds_value, number)
}

/** A volume as "150%", in the person's number format. */
@Composable
@ReadOnlyComposable
internal fun volumeLabel(volume: Float): String = percentLabel(volume)

/** A share as "80%", in the person's number format. */
@Composable
@ReadOnlyComposable
internal fun percentLabel(value: Float): String =
    NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format(value.toDouble())

/** A whole number as "-25", in the person's number format. */
@Composable
@ReadOnlyComposable
internal fun wholeLabel(value: Int): String = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(value.toLong())

/** An angle as "-15°", in the person's number format. */
@Composable
@ReadOnlyComposable
internal fun degreesLabel(degrees: Int): String =
    NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(degrees.toLong()) + "\u00B0"
