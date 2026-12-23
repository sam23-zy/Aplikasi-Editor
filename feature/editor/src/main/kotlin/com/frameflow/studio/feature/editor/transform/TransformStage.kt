package com.frameflow.studio.feature.editor.transform

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.stage.StageStill
import com.frameflow.studio.feature.editor.stage.StillLayer

/**
 * The main clip under Transform, over everything on the stage: the fingers zoom, pan and turn it
 * within the frame from where it is at the playhead. The preview cannot move its own picture, so
 * while they do, and until the rebuilt preview is ready, the clip's [still] is drawn where they put
 * it over black, as the frame shows it once the move is kept; titles and overlays are hidden under
 * it meanwhile. [still] is there while the preview is paused with the playhead in the clip.
 */
@Composable
internal fun BoxScope.TransformStage(
    still: StageStill?,
    playing: Boolean,
    onMoveStart: (String) -> Unit,
    onMoved: (String, LayerPlacement) -> Unit,
    interactive: Boolean = true,
) = StillLayer(
    still = still,
    playing = playing,
    onMoveStart = onMoveStart,
    onMoved = onMoved,
    description = stringResource(R.string.editor_transform_hint),
    tag = "transform",
    framed = false,
    backdrop = Color.Black,
    interactive = interactive,
)
