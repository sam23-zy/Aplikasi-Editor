package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

@Immutable
data class FfNavItem(val label: String, val icon: FfIcon, val selectedIcon: FfIcon, val testTag: String? = null)

/**
 * Bottom navigation: icon + label, no colour fills. The active item is shown
 * in full contrast with a filled icon and a short accent marker on top.
 */
@Composable
fun FfBottomBar(
    items: List<FfNavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.navigationBars,
) {
    val colors = FrameflowTheme.colors
    Column(modifier.fillMaxWidth().background(colors.canvas)) {
        FfDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(windowInsets)
                .height(64.dp)
                .selectableGroup(),
        ) {
            items.forEachIndexed { index, item ->
                val active = index == selected
                val tint = if (active) colors.textPrimary else colors.textTertiary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(item.testTag?.let { Modifier.testTag(it) } ?: Modifier)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .width(20.dp)
                            .height(2.dp)
                            .background(if (active) colors.accent else Color.Transparent, FrameflowTheme.shapes.tag),
                    )
                    Spacer(Modifier.height(10.dp))
                    FfIconImage(
                        icon = if (active) item.selectedIcon else item.icon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.label,
                        style = FrameflowTheme.typography.caption,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
