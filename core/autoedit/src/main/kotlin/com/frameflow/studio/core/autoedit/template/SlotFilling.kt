package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.plan.LeftOut
import com.frameflow.studio.core.autoedit.plan.LeftOutReason
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.model.MediaHint
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TemplateSlot

/**
 * Which picked item fills each slot of a template (design §9).
 *
 * Slots take the items in the order they were picked, in rounds, so with fewer items than slots
 * they are reused in order. Within a round a slot that prefers video takes the next video not yet
 * used in it, and one that prefers photos the next photo, when one is left; otherwise a slot takes
 * the next item. A slot passes over an item that cannot fill it. A pinned slot keeps the item the
 * person chose for it, and a card slot takes none.
 */
internal object SlotFilling {

    /**
     * An item for each slot: null for a card slot, and for one that no item can fill. [leftOut]
     * holds the pins that could not be kept, by slot, then the items no slot took, as picked.
     */
    class Assignment(val items: List<PlanItem?>, val leftOut: List<LeftOut>)

    /**
     * Fills [slots] with [items]; [fits] says whether an item can fill a slot, by its index. A slot in
     * [pinned] keeps its pin, and the item it would have had sits that round out, so a pin changes
     * only its own slot: the slots after it keep the items they had without it.
     */
    fun assign(slots: List<TemplateSlot>, items: List<PlanItem>, pinned: Map<Int, PlanItem>, fits: (PlanItem, Int) -> Boolean): Assignment {
        val chosen = arrayOfNulls<PlanItem>(slots.size)
        val takesMedia = BooleanArray(slots.size) { slots[it].art == null }
        val leftOut = ArrayList<LeftOut>()
        for ((slot, item) in pinned.toSortedMap()) {
            if (slot !in slots.indices || !takesMedia[slot]) continue
            when {
                !item.isReadable -> leftOut += LeftOut(item.asset.id, LeftOutReason.UNREADABLE)
                !fits(item, slot) -> leftOut += LeftOut(item.asset.id, LeftOutReason.TOO_SHORT)
                else -> chosen[slot] = item
            }
        }

        val usable = items.indices.filter { items[it].isReadable }
        val usedThisRound = BooleanArray(items.size)
        val placed = BooleanArray(items.size)
        for (slot in slots.indices) {
            if (!takesMedia[slot]) continue
            var pick = next(slots[slot].hint, items, usable, usedThisRound, slot, fits)
            if (pick < 0) {
                // Every item that could fill this slot has had its turn: a new round begins.
                usedThisRound.fill(false)
                pick = next(slots[slot].hint, items, usable, usedThisRound, slot, fits)
            }
            if (pick < 0) continue
            usedThisRound[pick] = true
            if (chosen[slot] != null) continue
            placed[pick] = true
            chosen[slot] = items[pick]
        }

        items.forEachIndexed { index, item ->
            val reason = when {
                placed[index] -> return@forEachIndexed
                !item.isReadable -> LeftOutReason.UNREADABLE
                slots.indices.any { takesMedia[it] && fits(item, it) } -> LeftOutReason.NO_ROOM
                else -> LeftOutReason.TOO_SHORT
            }
            leftOut += LeftOut(item.asset.id, reason)
        }
        return Assignment(chosen.toList(), leftOut)
    }

    /** The index of the item [slot] takes from those not yet used this round, or −1. */
    private fun next(
        hint: MediaHint,
        items: List<PlanItem>,
        usable: List<Int>,
        used: BooleanArray,
        slot: Int,
        fits: (PlanItem, Int) -> Boolean,
    ): Int {
        val open = usable.filter { !used[it] && fits(items[it], slot) }
        val preferred = when (hint) {
            MediaHint.ANY -> null
            MediaHint.PREFER_VIDEO -> MediaKind.VIDEO
            MediaHint.PREFER_PHOTO -> MediaKind.IMAGE
        }
        return open.firstOrNull { items[it].asset.kind == preferred } ?: open.firstOrNull() ?: -1
    }
}

/** A photo needs no analysis; a video does, to choose its footage. Sound alone fills no slot. */
internal val PlanItem.isReadable: Boolean
    get() = asset.isVisual && (asset.kind == MediaKind.IMAGE || analysis != null)
