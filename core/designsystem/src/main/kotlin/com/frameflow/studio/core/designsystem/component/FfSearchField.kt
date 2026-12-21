package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.R
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * Search input. The caller owns [state] and observes it, e.g.
 * `snapshotFlow { state.text.toString() }.collect(viewModel::onQueryChange)`.
 */
@Composable
fun FfSearchField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(colors.surface1, FrameflowTheme.shapes.medium)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FfIconImage(FfIcons.Search, null, Modifier.size(20.dp), tint = colors.textTertiary)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.text.isEmpty()) {
                Text(placeholder, style = FrameflowTheme.typography.body, color = colors.textTertiary, maxLines = 1)
            }
            BasicTextField(
                state = state,
                modifier = Modifier.fillMaxWidth(),
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { focusManager.clearFocus() },
            )
        }
        if (state.text.isNotEmpty()) {
            FfIconButton(
                icon = FfIcons.Close,
                contentDescription = stringResource(R.string.ff_cd_clear_search),
                onClick = { state.clearText() },
                tint = colors.textSecondary,
                iconSize = 20.dp,
            )
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}
