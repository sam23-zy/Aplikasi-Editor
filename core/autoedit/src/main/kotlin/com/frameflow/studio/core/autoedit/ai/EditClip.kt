package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.model.MediaKind
import kotlinx.serialization.Serializable

/**
 * A readable item as the AI sees it: its [number] in pick order from 1, and its [dateRank] (1 is the
 * oldest) when the phone knows when it was taken. The date itself is never sent.
 */
data class EditClip(val number: Int, val item: PlanItem, val dateRank: Int?) {
    val isPhoto: Boolean get() = item.asset.kind == MediaKind.IMAGE

    /** The clip's length, as the old planner read it: the file's, else what analysis measured; 0 for a photo. */
    val lengthUs: Long
        get() = if (isPhoto) 0 else item.asset.durationUs.takeIf { it > 0 } ?: item.analysis?.durationUs?.coerceAtLeast(0) ?: 0L
}

object EditClips {
    /**
     * Numbers [items] (the readable ones, as the caller gives them) in pick order. Ranks go by
     * `dateTakenMillis`, oldest first, equal dates in pick order; an unknown date has no rank.
     */
    fun of(items: List<PlanItem>): List<EditClip> {
        val ranks = items.indices
            .filter { items[it].asset.dateTakenMillis != null }
            .sortedWith(compareBy<Int> { items[it].asset.dateTakenMillis }.thenBy { it })
            .withIndex()
            .associate { (rank, index) -> index to rank + 1 }
        return items.mapIndexed { index, item -> EditClip(index + 1, item, ranks[index]) }
    }
}

/** A picture of [clip] at [atUs] (null for a photo), or, with [sound], the clip's sound. */
@Serializable
data class MediaKey(val clip: Int, val atUs: Long?, val sound: Boolean = false)
