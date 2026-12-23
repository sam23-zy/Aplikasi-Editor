package com.frameflow.studio.feature.editor.text

import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind

/** The title [id] on a text lane; null for anything else, caption cues included. */
internal fun ProjectDocument.titleOf(id: String): TextClip? =
    timeline.trackOf(id)?.takeIf { it.kind == TrackKind.TEXT }?.texts?.firstOrNull { it.id == id }

/**
 * Where a new title goes: at [playheadUs] for [TextClip.DEFAULT_US], or less when the project ends
 * sooner. At the very end it goes back far enough to be seen, ending with the project.
 */
internal fun newTitleSpan(playheadUs: Long, projectUs: Long): Pair<Long, Long> {
    val roomUs = projectUs - playheadUs
    return when {
        roomUs >= TextClip.DEFAULT_US || projectUs <= 0 -> playheadUs.coerceAtLeast(0) to TextClip.DEFAULT_US
        roomUs >= MIN_CLIP_US -> playheadUs to roomUs
        else -> (projectUs - TextClip.DEFAULT_US).coerceAtLeast(0) to minOf(TextClip.DEFAULT_US, projectUs).coerceAtLeast(MIN_CLIP_US)
    }
}

/** The largest size the title reaches: its keyframes' when it has some, else its own. */
internal fun TextClip.largestScale(): Float = if (keyframes.isEmpty()) placement.scale else keyframes.maxOf { it.placement.scale }

/** How far into a title the playhead goes when its panel opens away from it: past any way in. */
internal fun TextClip.editingTimeUs(): Long = startUs + minOf(durationUs / 2, TextAnimation.MAX_US)
