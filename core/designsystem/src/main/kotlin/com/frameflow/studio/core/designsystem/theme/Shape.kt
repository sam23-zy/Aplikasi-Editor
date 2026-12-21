package com.frameflow.studio.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/** Small radii: the app should feel like a tool, not a toy. */
@Immutable
data class FfShapes(
    val tag: RoundedCornerShape = RoundedCornerShape(4.dp),
    val small: RoundedCornerShape = RoundedCornerShape(6.dp),
    val medium: RoundedCornerShape = RoundedCornerShape(10.dp),
    val large: RoundedCornerShape = RoundedCornerShape(14.dp),
    val sheet: RoundedCornerShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
)

internal fun FfShapes.toMaterialShapes() = Shapes(
    extraSmall = tag,
    small = small,
    medium = medium,
    large = large,
    extraLarge = RoundedCornerShape(18.dp),
)
