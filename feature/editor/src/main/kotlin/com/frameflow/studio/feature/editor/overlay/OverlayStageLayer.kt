package com.frameflow.studio.feature.editor.overlay

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.stage.StageStill
import com.frameflow.studio.feature.editor.stage.StillLayer

/**
 * The selected overlay on the stage, beneath the titles. [still] is there while the preview is
 * paused with the playhead in the overlay; with [interactive], its frame shows where the overlay
 * is and the fingers move it: a drag moves it, a pinch sizes it and a twist turns it. [onMoveStart]
 * comes as the fingers pass the touch slop and [onMoved] once, as the last one lifts. Meanwhile,
 * and until the preview draws it again ([StageStill.shown]), its picture is drawn here. A tap is
 * left to the stage, which plays and pauses. TalkBack gets the same moves as actions; [label]
 * names the overlay for it.
 */
@Composable
internal fun BoxScope.OverlayStageLayer(
    still: StageStill?,
    playing: Boolean,
    onMoveStart: (String) -> Unit,
    onMoved: (String, LayerPlacement) -> Unit,
    label: String = "",
    interactive: Boolean = true,
) = StillLayer(
    still = still,
    playing = playing,
    onMoveStart = onMoveStart,
    onMoved = onMoved,
    description = stringResource(R.string.editor_overlay_description, label),
    tag = "overlay",
    framed = true,
    interactive = interactive,
)
