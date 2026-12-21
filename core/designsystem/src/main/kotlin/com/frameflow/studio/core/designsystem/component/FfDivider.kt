package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** A one-pixel hairline: the app separates content with these instead of boxes. */
@Composable
fun FfDivider(modifier: Modifier = Modifier, startInset: Dp = 0.dp, endInset: Dp = 0.dp) {
    HorizontalDivider(
        modifier = modifier.padding(start = startInset, end = endInset),
        thickness = Dp.Hairline,
        color = FrameflowTheme.colors.hairline,
    )
}
